package com.yeyito.littlechemistry.modifier;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import com.yeyito.littlechemistry.effect.DynamicEffects;
import com.yeyito.littlechemistry.effect.DynamicMobEffect;
import com.yeyito.littlechemistry.runtime.Engine;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runs modifiers (and invented effects' rules) on the server: stats as attribute modifiers and damage multipliers,
 * triggers, conditions and actions. Only entities that carry something are visited each tick (players are checked for
 * modified items), rule work per tick is capped, and everything an entity carries is re-derived from its synced data,
 * so nothing here needs saving except the attribute modifiers the entity saves itself.
 */
public final class ModifierEngine {
	/** Most actions run per server tick across the world; the rest wait for the next tick's turn. */
	public static final int MAX_ACTIONS_PER_TICK = 1500;
	/** Most entities a rule spawns (copies, spawns, puddles) per server tick. */
	public static final int MAX_SPAWNS_PER_TICK = 24;
	/** Most tracked bearers visited per level tick; a larger crowd is visited in turns. */
	public static final int MAX_BEARERS_PER_TICK = 600;
	static final int REFRESH_TICKS = 10;
	private static final String ATTRIBUTE_PREFIX = "mod/";

	/** A host-added condition type's code. */
	@FunctionalInterface
	public interface HostCondition {
		boolean test(ModifierContext context, RuleArgs args);
	}

	/** A host-added action type's code. */
	@FunctionalInterface
	public interface HostAction {
		void run(ModifierContext context, RuleArgs args);
	}

	/** Per-bearer transient state (cooldowns, shields, applied attribute modifiers, items in scope). */
	static final class BearerState {
		final Map<String, Long> cooldowns = new HashMap<>();
		long shieldUntil = Long.MIN_VALUE;
		final Map<Identifier, Applied> attributes = new LinkedHashMap<>();
		boolean reconciled;
		Map<String, ItemStack> scoped = Map.of();
		net.minecraft.core.BlockPos lastTrail;
	}

	record Applied(Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
	}

	/** One carrier of rules active on a bearer. */
	record Source(String key, String id, ModifierRules rules, int stacks, @Nullable DynamicModifierSpec spec,
			@Nullable DynamicContentDefinition owner, @Nullable ItemStack stack) {
	}

	private static final Map<String, HostCondition> HOST_CONDITIONS = new ConcurrentHashMap<>();
	private static final Map<String, HostAction> HOST_ACTIONS = new ConcurrentHashMap<>();
	private static final Map<ServerLevel, Set<LivingEntity>> TRACKED = new IdentityHashMap<>();
	private static final Map<LivingEntity, BearerState> STATES = new WeakHashMap<>();
	private static final Set<LivingEntity> COPIES = Collections.newSetFromMap(new WeakHashMap<>());
	private static final Set<UUID> PENDING_APPLIED = ConcurrentHashMap.newKeySet();
	private static final Map<ServerLevel, Integer> CURSOR = new IdentityHashMap<>();
	private static volatile long now;
	private static int actionsThisTick;
	private static int spawnsThisTick;
	private static int depth;
	private static long workNanos;
	private static long ticksMeasured;

	private ModifierEngine() {
	}

	/** Overworld game time the engine uses for durations and cooldowns. */
	public static long now() {
		return now;
	}

	/** Host code for a condition type it added with {@link RuleVocabulary#registerCondition}. */
	public static void hostCondition(String type, HostCondition code) {
		HOST_CONDITIONS.put(type, code);
	}

	public static void hostAction(String type, HostAction code) {
		HOST_ACTIONS.put(type, code);
	}

	static @Nullable HostCondition hostCondition(String type) {
		return HOST_CONDITIONS.get(type);
	}

	static @Nullable HostAction hostAction(String type) {
		return HOST_ACTIONS.get(type);
	}

	static void register() {
		ServerTickEvents.START_SERVER_TICK.register(server -> {
			now = server.overworld().getGameTime();
			actionsThisTick = 0;
			spawnsThisTick = 0;
		});
		ServerTickEvents.END_LEVEL_TICK.register(ModifierEngine::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (!(entity instanceof LivingEntity living)) return;
			if (!Modifiers.data(living).isEmpty() || hasRuleEffects(living)) track(level, living);
			if (PENDING_APPLIED.remove(living.getUUID())) {
				for (ModifierData.Entry entry : Modifiers.data(living).list()) {
					DynamicModifierSpec spec = Modifiers.spec(entry.id());
					if (spec != null) fire(level, living, entitySource(entry, spec), ModifierTrigger.APPLIED, null, null, 0);
				}
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			Set<LivingEntity> set = TRACKED.get(level);
			if (set != null && entity instanceof LivingEntity living) set.remove(living);
		});
		ServerLivingEntityEvents.AFTER_DEATH.register(ModifierEngine::died);
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> drops(context, drops));
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (level instanceof ServerLevel server && !Modifiers.data(player.getItemInHand(hand)).isEmpty()) {
				used(server, player, hand);
			}
			return InteractionResult.PASS;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			TemporaryBlocks.revertAll(server);
			TRACKED.clear();
			CURSOR.clear();
			synchronized (STATES) {
				STATES.clear();
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(TemporaryBlocks::tick);
	}

	// ---- bookkeeping ------------------------------------------------------------------------------------------------

	static void track(ServerLevel level, LivingEntity entity) {
		if (!level.getServer().isSameThread()) return;
		TRACKED.computeIfAbsent(level, ignored -> Collections.newSetFromMap(new IdentityHashMap<>())).add(entity);
	}

	static BearerState state(LivingEntity entity) {
		synchronized (STATES) {
			return STATES.computeIfAbsent(entity, ignored -> new BearerState());
		}
	}

	static boolean spendSpawn() {
		return spawnsThisTick++ < MAX_SPAWNS_PER_TICK;
	}

	static boolean isCopy(LivingEntity entity) {
		return COPIES.contains(entity);
	}

	static void markCopy(LivingEntity entity) {
		COPIES.add(entity);
	}

	/** Entities currently tracked (modifiers or rule effects) in a level. */
	public static int tracked(ServerLevel level) {
		Set<LivingEntity> set = TRACKED.get(level);
		return set == null ? 0 : set.size();
	}

	/** Average engine time per server tick (nanoseconds) since the last call; for benchmarks and commands. */
	public static long averageTickNanos() {
		long average = ticksMeasured == 0 ? 0 : workNanos / ticksMeasured;
		workNanos = 0;
		ticksMeasured = 0;
		return average;
	}

	private static boolean hasRuleEffects(LivingEntity entity) {
		if (entity.getActiveEffectsMap().isEmpty()) return false;
		for (Holder<MobEffect> holder : entity.getActiveEffectsMap().keySet()) {
			if (holder.value() instanceof DynamicMobEffect effect) {
				DynamicEffects.EffectBinding binding = effect.binding();
				if (binding != null && !binding.spec().rules().isEmpty()) return true;
			}
		}
		return false;
	}

	/**
	 * An invented effect with rules started on ({@code started}) or left an entity: track it so its rules run, and
	 * run its {@code applied} / {@code removed} rules.
	 */
	public static void effectChanged(LivingEntity entity, DynamicContentDefinition owner, DynamicEffectSpec spec,
			int amplifier, boolean started) {
		if (spec.rules().isEmpty() || !(entity.level() instanceof ServerLevel level)) return;
		if (started) track(level, entity);
		fire(level, entity, new Source("f/" + spec.id(), spec.id(), spec.rules(), amplifier + 1, null, owner, null),
				started ? ModifierTrigger.APPLIED : ModifierTrigger.REMOVED, null, null, 0);
	}

	// ---- sources ----------------------------------------------------------------------------------------------------

	static Source entitySource(ModifierData.Entry entry, DynamicModifierSpec spec) {
		ModifierRegistry.Known known = ModifierRegistry.find(spec.id());
		return new Source("e/" + spec.id(), spec.id(), spec.rules(), entry.stacks(), spec,
				known == null ? null : known.owner(), null);
	}

	private static final EquipmentSlot[] EQUIPMENT = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD,
			EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.BODY};

	/** Everything carrying rules on {@code entity}: its modifiers, rule effects, and modified items in scope. */
	static List<Source> sources(LivingEntity entity) {
		List<Source> sources = null;
		for (ModifierData.Entry entry : Modifiers.data(entity).list()) {
			DynamicModifierSpec spec = Modifiers.spec(entry.id());
			if (spec == null) continue;
			if (sources == null) sources = new ArrayList<>(4);
			sources.add(entitySource(entry, spec));
		}
		if (!entity.getActiveEffectsMap().isEmpty()) {
			for (Map.Entry<Holder<MobEffect>, MobEffectInstance> effect : entity.getActiveEffectsMap().entrySet()) {
				if (!(effect.getKey().value() instanceof DynamicMobEffect dynamic)) continue;
				DynamicEffects.EffectBinding binding = dynamic.binding();
				if (binding == null) continue;
				DynamicEffectSpec spec = binding.spec();
				if (spec.rules().isEmpty()) continue;
				if (sources == null) sources = new ArrayList<>(4);
				sources.add(new Source("f/" + spec.id(), spec.id(), spec.rules(), effect.getValue().getAmplifier() + 1,
						null, binding.definition(), null));
			}
		}
		for (EquipmentSlot slot : EQUIPMENT) {
			ItemStack stack = entity.getItemBySlot(slot);
			if (stack.isEmpty() || stack.get(Modifiers.COMPONENT) == null) continue;
			sources = itemSources(sources, stack, slot.getName(), slot);
		}
		if (entity instanceof Player player) {
			Inventory inventory = player.getInventory();
			int selected = inventory.getSelectedSlot();
			for (int index = 0; index < Inventory.INVENTORY_SIZE; index++) {
				if (index == selected) continue;
				ItemStack stack = inventory.getItem(index);
				if (stack.isEmpty() || stack.get(Modifiers.COMPONENT) == null) continue;
				sources = itemSources(sources, stack, "slot" + index, null);
			}
		}
		return sources == null ? List.of() : sources;
	}

	private static List<Source> itemSources(@Nullable List<Source> sources, ItemStack stack, String where,
			@Nullable EquipmentSlot slot) {
		for (ModifierData.Entry entry : Modifiers.data(stack).list()) {
			DynamicModifierSpec spec = Modifiers.spec(entry.id());
			if (spec == null || !inScope(ItemKinds.scope(spec, stack), slot)) continue;
			if (sources == null) sources = new ArrayList<>(4);
			ModifierRegistry.Known known = ModifierRegistry.find(spec.id());
			sources.add(new Source("i/" + where + "/" + spec.id(), spec.id(), spec.rules(), entry.stacks(), spec,
					known == null ? null : known.owner(), stack));
		}
		return sources;
	}

	private static boolean inScope(ItemScope scope, @Nullable EquipmentSlot slot) {
		return switch (scope) {
			case MAINHAND -> slot == EquipmentSlot.MAINHAND;
			case HANDS -> slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND;
			case WORN -> slot != null && slot.isArmor();
			case CARRIED -> true;
		};
	}

	// ---- ticking ----------------------------------------------------------------------------------------------------

	private static void tick(ServerLevel level) {
		long started = System.nanoTime();
		List<LivingEntity> bearers = new ArrayList<>(level.players());
		Set<LivingEntity> tracked = TRACKED.get(level);
		if (tracked != null && !tracked.isEmpty()) {
			List<LivingEntity> others = new ArrayList<>(tracked.size());
			for (LivingEntity entity : tracked) if (!(entity instanceof Player)) others.add(entity);
			int count = others.size();
			if (count > MAX_BEARERS_PER_TICK) {
				int start = CURSOR.getOrDefault(level, 0) % count;
				CURSOR.put(level, start + MAX_BEARERS_PER_TICK);
				for (int index = 0; index < MAX_BEARERS_PER_TICK; index++) bearers.add(others.get((start + index) % count));
			} else bearers.addAll(others);
		}
		for (LivingEntity bearer : bearers) {
			if (bearer.isRemoved() || !bearer.isAlive()) {
				if (tracked != null) tracked.remove(bearer);
				continue;
			}
			visit(level, bearer, tracked);
		}
		workNanos += System.nanoTime() - started;
		ticksMeasured++;
	}

	private static void visit(ServerLevel level, LivingEntity bearer, @Nullable Set<LivingEntity> tracked) {
		boolean player = bearer instanceof Player;
		boolean refresh = Math.floorMod(now + bearer.getId(), REFRESH_TICKS) == 0;
		if (player && !refresh && Modifiers.data(bearer).isEmpty()) {
			// Players: items are checked every tick only for tick rules; cheap exit when nothing is held.
			if (!anyModified(bearer)) return;
		}
		BearerState state = state(bearer);
		if (!state.reconciled) reconcile(bearer, state);
		if (refresh) expire(level, bearer);
		List<Source> sources = sources(bearer);
		if (refresh) {
			refreshAttributes(level, bearer, state, sources);
			scopeChanges(level, bearer, state, sources);
		}
		if (sources.isEmpty()) {
			if (!player && tracked != null && Modifiers.data(bearer).isEmpty() && state.attributes.isEmpty()) {
				tracked.remove(bearer);
			}
			return;
		}
		for (Source source : sources) {
			List<ModifierRule> rules = source.rules().rules();
			for (int index = 0; index < rules.size(); index++) {
				ModifierRule rule = rules.get(index);
				if (rule.trigger() != ModifierTrigger.TICK) continue;
				if (Math.floorMod(now + bearer.getId(), rule.interval()) != 0) continue;
				runRule(level, bearer, state, source, index, rule, ModifierTrigger.TICK,
						bearer instanceof net.minecraft.world.entity.Mob mob ? mob.getTarget() : null, null, 0);
			}
		}
	}

	private static boolean anyModified(LivingEntity entity) {
		for (EquipmentSlot slot : EQUIPMENT) {
			ItemStack stack = entity.getItemBySlot(slot);
			if (!stack.isEmpty() && stack.get(Modifiers.COMPONENT) != null) return true;
		}
		return false;
	}

	/** Ends timed modifiers on the entity and, for players, on stacks in the inventory. */
	private static void expire(ServerLevel level, LivingEntity bearer) {
		for (ModifierData.Entry entry : Modifiers.data(bearer).list()) {
			if (!entry.permanent() && entry.until() <= now) removeEntity(level, bearer, entry.id(), true);
		}
		if (!(bearer instanceof Player player)) return;
		Inventory inventory = player.getInventory();
		for (int index = 0; index < inventory.getContainerSize(); index++) {
			ItemStack stack = inventory.getItem(index);
			if (stack.isEmpty()) continue;
			ModifierData data = stack.get(Modifiers.COMPONENT);
			if (data == null) continue;
			for (ModifierData.Entry entry : data.list()) {
				if (entry.permanent() || entry.until() > now) continue;
				DynamicModifierSpec spec = Modifiers.spec(entry.id());
				Modifiers.remove(stack, entry.id());
				if (spec == null) continue;
				ModifierRegistry.Known known = ModifierRegistry.find(spec.id());
				fire(level, bearer, new Source("i/slot" + index + "/" + spec.id(), spec.id(), spec.rules(), entry.stacks(),
						spec, known == null ? null : known.owner(), stack), ModifierTrigger.EXPIRED, null, null, 0);
			}
		}
	}

	/** {@code applied}/{@code removed} rules of item modifiers entering and leaving their scope. */
	private static void scopeChanges(ServerLevel level, LivingEntity bearer, BearerState state, List<Source> sources) {
		Map<String, ItemStack> now = new HashMap<>();
		for (Source source : sources) if (source.stack() != null) now.put(source.key(), source.stack());
		if (now.isEmpty() && state.scoped.isEmpty()) return;
		Map<String, ItemStack> before = state.scoped;
		state.scoped = now;
		for (Source source : sources) {
			if (source.stack() == null || before.containsKey(source.key())) continue;
			fire(level, bearer, source, ModifierTrigger.APPLIED, null, null, 0);
		}
		for (Map.Entry<String, ItemStack> left : before.entrySet()) {
			if (now.containsKey(left.getKey())) continue;
			String id = left.getKey().substring(left.getKey().lastIndexOf('/') + 1);
			DynamicModifierSpec spec = Modifiers.spec(id);
			if (spec == null || !spec.rules().has(ModifierTrigger.REMOVED)) continue;
			ModifierRegistry.Known known = ModifierRegistry.find(id);
			fire(level, bearer, new Source(left.getKey(), id, spec.rules(), 1, spec, known == null ? null : known.owner(),
					left.getValue()), ModifierTrigger.REMOVED, null, null, 0);
		}
	}

	// ---- attributes -------------------------------------------------------------------------------------------------

	/** Adopts this engine's attribute modifiers the entity saved, so stale ones are removed on the next refresh. */
	private static void reconcile(LivingEntity entity, BearerState state) {
		state.reconciled = true;
		for (Holder<Attribute> holder : BuiltInRegistries.ATTRIBUTE.asHolderIdMap()) {
			AttributeInstance instance = entity.getAttribute(holder);
			if (instance == null) continue;
			for (AttributeModifier modifier : instance.getModifiers()) {
				if (Engine.NAMESPACE.equals(modifier.id().getNamespace()) && modifier.id().getPath().startsWith(ATTRIBUTE_PREFIX)) {
					state.attributes.put(modifier.id(), new Applied(holder, modifier.amount(), modifier.operation()));
				}
			}
		}
	}

	static void refreshAttributes(ServerLevel level, LivingEntity bearer, BearerState state, List<Source> sources) {
		Map<Identifier, Applied> desired = new LinkedHashMap<>();
		for (Source source : sources) {
			List<ModifierStat> stats = source.rules().stats();
			for (int index = 0; index < stats.size(); index++) {
				ModifierStat stat = stats.get(index);
				if (!stat.stat().equals("attribute")) continue;
				Identifier attributeId = Identifier.tryParse(stat.key());
				Holder<Attribute> holder = attributeId == null ? null
						: BuiltInRegistries.ATTRIBUTE.get(attributeId).map(found -> (Holder<Attribute>) found).orElse(null);
				if (holder == null || bearer.getAttribute(holder) == null) continue;
				if (stat.conditional() && !statHolds(level, bearer, state, source, stat, null, null, 0)) continue;
				String kind = source.key().substring(0, 1);
				Identifier id = Engine.id(ATTRIBUTE_PREFIX + kind + "/" + source.id() + "/" + attributeId.getNamespace()
						+ "/" + attributeId.getPath() + "/" + index);
				AttributeModifier.Operation operation = operation(stat.operation());
				double amount = stat.amount() * source.stacks();
				Applied previous = desired.get(id);
				desired.put(id, new Applied(holder, previous == null ? amount : previous.amount() + amount, operation));
			}
		}
		if (desired.equals(state.attributes)) return;
		float maxBefore = bearer.getMaxHealth();
		boolean fullBefore = bearer.getHealth() >= maxBefore - 0.01F;
		for (Map.Entry<Identifier, Applied> applied : new ArrayList<>(state.attributes.entrySet())) {
			Applied want = desired.get(applied.getKey());
			if (Objects.equals(want, applied.getValue())) continue;
			AttributeInstance instance = bearer.getAttribute(applied.getValue().attribute());
			if (instance != null) instance.removeModifier(applied.getKey());
			state.attributes.remove(applied.getKey());
		}
		for (Map.Entry<Identifier, Applied> want : desired.entrySet()) {
			if (state.attributes.containsKey(want.getKey())) continue;
			AttributeInstance instance = bearer.getAttribute(want.getValue().attribute());
			if (instance == null) continue;
			instance.removeModifier(want.getKey());
			instance.addPermanentModifier(new AttributeModifier(want.getKey(), want.getValue().amount(),
					want.getValue().operation()));
			state.attributes.put(want.getKey(), want.getValue());
		}
		float maxAfter = bearer.getMaxHealth();
		if (fullBefore && maxAfter > maxBefore) bearer.setHealth(maxAfter);
		else if (bearer.getHealth() > maxAfter) bearer.setHealth(maxAfter);
	}

	private static AttributeModifier.Operation operation(String name) {
		for (AttributeModifier.Operation operation : AttributeModifier.Operation.values()) {
			if (operation.getSerializedName().equals(name)) return operation;
		}
		return AttributeModifier.Operation.ADD_VALUE;
	}

	private static boolean statHolds(ServerLevel level, LivingEntity bearer, BearerState state, Source source,
			ModifierStat stat, @Nullable Entity other, @Nullable DamageSource damage, float amount) {
		ModifierContext context = context(level, bearer, source, ModifierTrigger.TICK, other, damage, amount);
		for (RuleCondition condition : stat.when()) {
			if (!RuleExecutors.holds(condition, context, state, source.key() + "#stat")) return false;
		}
		return true;
	}

	// ---- applying and removing --------------------------------------------------------------------------------------

	static boolean applyEntity(ServerLevel level, LivingEntity entity, DynamicModifierSpec spec, int stacks, int ticks) {
		ModifierData data = Modifiers.data(entity);
		boolean deferred = !level.getServer().isSameThread() || level.getEntity(entity.getUUID()) != entity;
		if (!spec.group().isEmpty()) {
			for (ModifierData.Entry entry : data.list()) {
				if (entry.id().equals(spec.id())) continue;
				DynamicModifierSpec other = Modifiers.spec(entry.id());
				if (other != null && other.group().equals(spec.group())) {
					if (deferred) data = data.with(entry.id(), 0, -1);
					else {
						removeEntity(level, entity, entry.id(), false);
						data = Modifiers.data(entity);
					}
				}
			}
		}
		ModifierData.Entry existing = data.get(spec.id());
		int before = existing == null ? 0 : existing.stacks();
		int after = Math.min(spec.maxStacks(), before + stacks);
		long until = Modifiers.until(spec, ticks);
		if (existing != null && existing.permanent() && ticks == 0) until = -1;
		ModifierData next = data.with(spec.id(), after, until);
		if (next == data && existing == null) return false;
		entity.setAttached(Modifiers.ENTITY, next);
		BearerState state = state(entity);
		if (!state.reconciled) reconcile(entity, state);
		refreshAttributes(level, entity, state, sources(entity));
		if (deferred) {
			if (before == 0) PENDING_APPLIED.add(entity.getUUID());
			return true;
		}
		track(level, entity);
		if (before == 0) fire(level, entity, entitySource(next.get(spec.id()), spec), ModifierTrigger.APPLIED, null, null, 0);
		return true;
	}

	static void removeEntity(ServerLevel level, LivingEntity entity, String id, boolean expired) {
		ModifierData data = Modifiers.data(entity);
		ModifierData.Entry entry = data.get(id);
		if (entry == null) return;
		ModifierData next = data.with(id, 0, -1);
		if (next.isEmpty()) entity.removeAttached(Modifiers.ENTITY);
		else entity.setAttached(Modifiers.ENTITY, next);
		BearerState state = state(entity);
		if (!state.reconciled) reconcile(entity, state);
		refreshAttributes(level, entity, state, sources(entity));
		DynamicModifierSpec spec = Modifiers.spec(id);
		if (spec != null) {
			fire(level, entity, entitySource(entry, spec), expired ? ModifierTrigger.EXPIRED : ModifierTrigger.REMOVED,
					null, null, 0);
		}
	}

	// ---- triggers ---------------------------------------------------------------------------------------------------

	static ModifierContext context(ServerLevel level, LivingEntity bearer, Source source, ModifierTrigger trigger,
			@Nullable Entity other, @Nullable DamageSource damage, float amount) {
		return new ModifierContext(level, bearer, trigger, source.id(), source.stacks(), source.spec(), source.stack(),
				source.owner(), other, damage, amount);
	}

	/** Runs {@code source}'s rules for {@code trigger}. */
	static void fire(ServerLevel level, LivingEntity bearer, Source source, ModifierTrigger trigger, @Nullable Entity other,
			@Nullable DamageSource damage, float amount) {
		if (!source.rules().has(trigger)) return;
		BearerState state = state(bearer);
		List<ModifierRule> rules = source.rules().rules();
		for (int index = 0; index < rules.size(); index++) {
			ModifierRule rule = rules.get(index);
			if (rule.trigger() == trigger) runRule(level, bearer, state, source, index, rule, trigger, other, damage, amount);
		}
	}

	private static void fireAll(ServerLevel level, LivingEntity bearer, ModifierTrigger trigger, @Nullable Entity other,
			@Nullable DamageSource damage, float amount) {
		for (Source source : sources(bearer)) fire(level, bearer, source, trigger, other, damage, amount);
	}

	private static void runRule(ServerLevel level, LivingEntity bearer, BearerState state, Source source, int index,
			ModifierRule rule, ModifierTrigger trigger, @Nullable Entity other, @Nullable DamageSource damage, float amount) {
		if (depth > 2 || actionsThisTick >= MAX_ACTIONS_PER_TICK) return;
		ModifierContext context = context(level, bearer, source, trigger, other, damage, amount);
		String ruleKey = source.key() + "#" + index;
		Double cooldown = null;
		for (RuleCondition condition : rule.when()) {
			if (!RuleExecutors.holds(condition, context, state, ruleKey)) return;
			if (condition.type().equals("cooldown")) cooldown = condition.read().number("seconds");
		}
		if (cooldown != null) state.cooldowns.put(ruleKey, now + Math.round(cooldown * 20));
		depth++;
		try {
			for (RuleAction action : rule.then()) {
				if (actionsThisTick++ >= MAX_ACTIONS_PER_TICK) return;
				try {
					RuleExecutors.run(action, context, state);
				} catch (RuntimeException failure) {
					Engine.LOGGER.warn("Modifier {} rule {} action {} failed: {}", source.id(), index, action.type(),
							failure.toString());
				}
				if (!bearer.isAlive() && trigger != ModifierTrigger.DEATH) return;
			}
		} finally {
			depth--;
		}
	}

	// ---- damage -----------------------------------------------------------------------------------------------------

	/** Whether a shield action currently blocks this damage. */
	public static boolean shielded(LivingEntity victim, DamageSource source) {
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
		BearerState state;
		synchronized (STATES) {
			state = STATES.get(victim);
		}
		return state != null && state.shieldUntil > now;
	}

	/** Damage after the victim's damage_taken and the attacker's damage_dealt stats. */
	public static float modifyDamage(LivingEntity victim, ServerLevel level, DamageSource source, float damage) {
		if (!Float.isFinite(damage) || damage <= 0) return damage;
		Entity attacker = source.getEntity();
		double multiplier = multiplier(level, victim, "damage_taken", attacker, source, damage);
		if (attacker instanceof LivingEntity living && attacker != victim) {
			multiplier *= multiplier(level, living, "damage_dealt", victim, source, damage);
		}
		return (float) (damage * multiplier);
	}

	private static double multiplier(ServerLevel level, LivingEntity bearer, String kind, @Nullable Entity other,
			DamageSource damage, float amount) {
		List<Source> sources = sources(bearer);
		if (sources.isEmpty()) return 1;
		double multiplier = 1;
		BearerState state = null;
		for (Source source : sources) {
			for (ModifierStat stat : source.rules().stats()) {
				if (!stat.stat().equals(kind) || !RuleExecutors.damageIs(damage, stat.key())) continue;
				if (stat.conditional()) {
					if (state == null) state = state(bearer);
					if (!statHolds(level, bearer, state, source, stat, other, damage, amount)) continue;
				}
				multiplier *= Math.pow(stat.amount(), source.stacks());
			}
		}
		return multiplier;
	}

	/** After damage landed: the victim's hurt rules and the attacker's hit rules. */
	public static void hurt(LivingEntity victim, ServerLevel level, DamageSource source, float damage) {
		if (depth > 1) return;
		fireAll(level, victim, ModifierTrigger.HURT, source.getEntity(), source, damage);
		if (source.getEntity() instanceof LivingEntity attacker && attacker != victim && attacker.isAlive()) {
			fireAll(level, attacker, ModifierTrigger.HIT, victim, source, damage);
		}
	}

	private static void died(LivingEntity entity, DamageSource source) {
		if (!(entity.level() instanceof ServerLevel level)) return;
		fireAll(level, entity, ModifierTrigger.DEATH, source.getEntity(), source, 0);
		if (source.getEntity() instanceof LivingEntity killer && killer != entity && killer.isAlive()) {
			fireAll(level, killer, ModifierTrigger.KILL, entity, source, 0);
		}
		Set<LivingEntity> set = TRACKED.get(level);
		if (set != null && !(entity instanceof Player)) set.remove(entity);
	}

	private static void drops(LootContext context, List<ItemStack> drops) {
		if (drops.isEmpty() || !context.hasParameter(LootContextParams.DAMAGE_SOURCE)) return;
		if (!(context.getOptional(LootContextParams.THIS_ENTITY) instanceof LivingEntity entity)) return;
		if (!(entity.level() instanceof ServerLevel level)) return;
		double multiplier = statMultiplier(level, entity, "drops");
		if (multiplier == 1) return;
		List<ItemStack> result = new ArrayList<>();
		for (ItemStack stack : drops) {
			double scaled = stack.getCount() * multiplier;
			int count = (int) Math.floor(scaled);
			if (context.getRandom().nextDouble() < scaled - count) count++;
			while (count > 0) {
				int part = Math.min(count, stack.getMaxStackSize());
				result.add(stack.copyWithCount(part));
				count -= part;
			}
		}
		drops.clear();
		drops.addAll(result);
	}

	/** Experience multiplier of the bearer's xp stats (unconditional ones and those whose conditions hold). */
	public static int experience(LivingEntity entity, int base) {
		if (base <= 0 || !(entity.level() instanceof ServerLevel level)) return base;
		double multiplier = statMultiplier(level, entity, "xp");
		return multiplier == 1 ? base : (int) Math.round(base * multiplier);
	}

	private static double statMultiplier(ServerLevel level, LivingEntity entity, String kind) {
		double multiplier = 1;
		BearerState state = null;
		for (Source source : sources(entity)) {
			for (ModifierStat stat : source.rules().stats()) {
				if (!stat.stat().equals(kind)) continue;
				if (stat.conditional()) {
					if (state == null) state = state(entity);
					if (!statHolds(level, entity, state, source, stat, null, null, 0)) continue;
				}
				multiplier *= Math.pow(stat.amount(), source.stacks());
			}
		}
		return multiplier;
	}

	// ---- use --------------------------------------------------------------------------------------------------------

	private static void used(ServerLevel level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		for (ModifierData.Entry entry : Modifiers.data(stack).list()) {
			DynamicModifierSpec spec = Modifiers.spec(entry.id());
			if (spec == null || !spec.rules().has(ModifierTrigger.USE)) continue;
			ModifierRegistry.Known known = ModifierRegistry.find(spec.id());
			fire(level, player, new Source("i/" + hand.name() + "/" + spec.id(), spec.id(), spec.rules(), entry.stacks(),
					spec, known == null ? null : known.owner(), stack), ModifierTrigger.USE, null, null, 0);
		}
	}

	private static final Set<ItemStack> USING = Collections.newSetFromMap(new IdentityHashMap<>());

	/** Uses a carried stack as if its holder right-clicked it with it in hand (a Volatile consumable going off). */
	static void useCarried(ServerLevel level, Player player, ItemStack stack) {
		if (!USING.add(stack)) return;
		try {
			ItemStack held = player.getItemInHand(InteractionHand.OFF_HAND);
			boolean inOffhand = held == stack;
			if (!inOffhand) player.setItemInHand(InteractionHand.OFF_HAND, stack);
			try {
				net.minecraft.world.InteractionResult result = stack.use(level, player, InteractionHand.OFF_HAND);
				if (player.isUsingItem() && player.getUseItem() == stack) {
					ItemStack finished = stack.finishUsingItem(level, player);
					player.stopUsingItem();
					if (finished != stack && !finished.isEmpty()) player.getInventory().placeItemBackInInventory(finished, net.minecraft.util.Prediction.SERVER_ONLY);
				}
				if (result instanceof InteractionResult.Success success && success.heldItemTransformedTo() != null
						&& success.heldItemTransformedTo() != stack) {
					ItemStack transformed = success.heldItemTransformedTo();
					if (!transformed.isEmpty()) player.getInventory().placeItemBackInInventory(transformed, net.minecraft.util.Prediction.SERVER_ONLY);
				}
			} finally {
				if (!inOffhand) player.setItemInHand(InteractionHand.OFF_HAND, held);
			}
		} finally {
			USING.remove(stack);
		}
	}
}
