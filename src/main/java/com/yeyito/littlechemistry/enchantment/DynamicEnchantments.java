package com.yeyito.littlechemistry.enchantment;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicEnchantmentSpec;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The fixed pool of enchantment carriers ({@code little_chemistry:generated_0..127}, shipped as datapack entries so they
 * exist in every server and client enchantment registry) and their live binding to generated enchantment definitions.
 *
 * <p>Enchantments are a data-driven registry loaded at startup and synced to clients. Binding never adds registry
 * entries: it swaps the carrier holder's value for an {@link Enchantment} built from the definition (name, items,
 * weight, costs, slots, exclusive set, vanilla effect components) and rebinds the carrier's membership in existing
 * enchantment tags ({@code #in_enchanting_table}, {@code #tradeable}, {@code #curse}, ...), on the server and on every
 * client from the synchronized catalog. Every vanilla path (table, books, anvil, grindstone, loot, trades, effects,
 * tooltips) then sees it. A freed carrier gets its inert datapack value back and leaves every tag.</p>
 */
public final class DynamicEnchantments {
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(com.yeyito.littlechemistry.LittleChemistry.MOD_ID);
	public static final String CARRIER_PREFIX = "generated_";
	private static final List<ResourceKey<Enchantment>> KEYS;
	private static final Map<ResourceKey<Enchantment>, Integer> SLOT_BY_KEY;

	static {
		List<ResourceKey<Enchantment>> keys = new ArrayList<>();
		Map<ResourceKey<Enchantment>, Integer> slots = new HashMap<>();
		for (int slot = 0; slot < DynamicEnchantmentSpec.SLOTS; slot++) {
			ResourceKey<Enchantment> key = ResourceKey.create(Registries.ENCHANTMENT, Identifier.fromNamespaceAndPath(LittleChemistry.MOD_ID, CARRIER_PREFIX + slot));
			keys.add(key);
			slots.put(key, slot);
		}
		KEYS = List.copyOf(keys);
		SLOT_BY_KEY = Map.copyOf(slots);
	}

	/** One generated enchantment bound to its carrier on one side. */
	public record Binding(int slot, DynamicContentDefinition definition, DynamicEnchantmentSpec spec,
			DynamicEnchantmentTargets supported, DynamicEnchantmentTargets primary) {
	}

	/** Where the client side binds (set by the client entrypoint; absent on a dedicated server). */
	public interface ClientTarget {
		@Nullable RegistryAccess registryAccess();

		boolean isSameThread();

		void execute(Runnable task);
	}

	private static final Side SERVER = new Side("server");
	private static final Side CLIENT = new Side("client");
	private static volatile List<DynamicContentDefinition> latest = List.of();
	private static volatile @Nullable MinecraftServer server;
	private static volatile @Nullable ClientTarget client;

	private DynamicEnchantments() {
	}

	public static ResourceKey<Enchantment> key(int slot) {
		return KEYS.get(slot);
	}

	/** The carrier slot of an enchantment holder, or -1 for any other enchantment. */
	public static int slotOf(Holder<Enchantment> holder) {
		return holder.unwrapKey().map(key -> SLOT_BY_KEY.getOrDefault(key, -1)).orElse(-1);
	}

	/** The binding of an enchantment value on either side, or null for vanilla and unbound carriers. */
	public static @Nullable Binding binding(Enchantment value) {
		Binding binding = SERVER.byValue.get(value);
		return binding != null ? binding : CLIENT.byValue.get(value);
	}

	/** A carrier whose slot is bound to nothing on this side: present on old items, shown and applied nowhere. */
	public static boolean isUnboundCarrier(Holder<Enchantment> holder) {
		int slot = slotOf(holder);
		return slot >= 0 && binding(holder.value()) == null;
	}

	/** The running server's registries (for verify and references), or null outside a server. */
	public static @Nullable RegistryAccess serverRegistries() {
		MinecraftServer current = server;
		return current == null ? null : current.registryAccess();
	}

	public static void serverStarting(MinecraftServer started) {
		server = started;
		SERVER.reset();
	}

	public static void serverStopped(MinecraftServer stopped) {
		if (server == stopped) {
			server = null;
			SERVER.reset();
		}
	}

	public static void setClientTarget(@Nullable ClientTarget target) {
		client = target;
		CLIENT.reset();
	}

	/** Drops client bindings (on disconnect); the next catalog binds the new connection's registry. */
	public static void clientDisconnected() {
		CLIENT.reset();
	}

	/** Called whenever this process's visible catalog changes. */
	public static void rebind(Collection<DynamicContentDefinition> definitions) {
		List<DynamicContentDefinition> enchantments = new ArrayList<>();
		for (DynamicContentDefinition definition : definitions) {
			if (definition.enchantment() != null && definition.enchantment().slot() >= 0) enchantments.add(definition);
		}
		latest = List.copyOf(enchantments);
		MinecraftServer currentServer = server;
		if (currentServer != null) {
			if (currentServer.isSameThread()) applyServer(currentServer);
			else currentServer.execute(() -> applyServer(currentServer));
		}
		ClientTarget currentClient = client;
		if (currentClient != null) {
			if (currentClient.isSameThread()) applyClient(currentClient);
			else currentClient.execute(() -> applyClient(currentClient));
		}
	}

	/** Binds a client connection's registry to the current catalog (also after it reconnects). */
	public static void applyClient(ClientTarget target) {
		RegistryAccess access = target.registryAccess();
		if (access == null) return;
		Registry<Enchantment> registry = access.lookupOrThrow(Registries.ENCHANTMENT);
		// An integrated server may share its registries with its own client; the server side already bound them.
		if (registry == SERVER.registry) return;
		CLIENT.apply(access, latest, null);
	}

	/** Binds the server side to a registry directly (tests: no running server). */
	static void bindServerSide(RegistryAccess access, Collection<DynamicContentDefinition> definitions) {
		List<DynamicContentDefinition> enchantments = new ArrayList<>();
		for (DynamicContentDefinition definition : definitions) {
			if (definition.enchantment() != null && definition.enchantment().slot() >= 0) enchantments.add(definition);
		}
		SERVER.apply(access, enchantments, null);
	}

	private static void applyServer(MinecraftServer target) {
		if (server != target) return;
		SERVER.apply(target.registryAccess(), latest, target);
	}

	/** Builds the enchantment value a definition binds to, reporting every problem (used by verify). */
	public static Enchantment build(RegistryAccess access, DynamicEnchantmentSpec spec,
			Map<String, Integer> slotsByContentName, Consumer<String> problems) {
		Registry<Enchantment> registry = access.lookupOrThrow(Registries.ENCHANTMENT);
		var items = access.lookupOrThrow(Registries.ITEM);
		DynamicEnchantmentTargets supported = DynamicEnchantmentTargets.resolve(spec.supportedItems(), items, problems);
		Optional<HolderSet<net.minecraft.world.item.Item>> primary = spec.primaryItems().isEmpty() ? Optional.empty()
				: Optional.of(DynamicEnchantmentTargets.resolve(spec.primaryItems(), items, problems).vanillaSet());
		List<EquipmentSlotGroup> groups = new ArrayList<>();
		for (String name : spec.slots()) {
			for (EquipmentSlotGroup group : EquipmentSlotGroup.values()) {
				if (group.getSerializedName().equals(name)) groups.add(group);
			}
		}
		Enchantment.EnchantmentDefinition definition = new Enchantment.EnchantmentDefinition(supported.vanillaSet(),
				primary, spec.weight(), spec.maxLevel(),
				new Enchantment.Cost(spec.minCostBase(), spec.minCostPerLevel()),
				new Enchantment.Cost(spec.maxCostBase(), spec.maxCostPerLevel()), spec.anvilCost(), List.copyOf(groups));
		HolderSet<Enchantment> exclusive = exclusiveSet(registry, spec.exclusiveWith(), slotsByContentName, problems);
		for (String tag : spec.tags()) {
			Identifier id = Identifier.tryParse(tag);
			if (id == null || registry.get(TagKey.create(Registries.ENCHANTMENT, id)).isEmpty()) {
				problems.accept("Unknown enchantment tag #" + tag + " in tags (it must already exist, e.g. "
						+ "minecraft:smelts_loot or minecraft:exclusive_set/damage)");
			}
		}
		DataComponentMap effects = effects(access, spec.effects(), problems);
		return new Enchantment(Component.literal(spec.name()), definition, exclusive, effects);
	}

	/** Decodes a vanilla {@code effects} object with this side's registries. */
	public static DataComponentMap effects(RegistryAccess access, String json, Consumer<String> problems) {
		JsonElement parsed;
		try {
			parsed = JsonParser.parseString(json);
		} catch (RuntimeException invalid) {
			problems.accept("Enchantment effects are not valid JSON: " + invalid.getMessage());
			return DataComponentMap.EMPTY;
		}
		if (!parsed.isJsonObject()) {
			problems.accept("Enchantment effects must be a JSON object keyed by effect component (e.g. minecraft:damage)");
			return DataComponentMap.EMPTY;
		}
		DataResult<DataComponentMap> decoded = EnchantmentEffectComponents.CODEC.parse(
				RegistryOps.create(JsonOps.INSTANCE, access), parsed);
		if (decoded.error().isPresent()) {
			problems.accept("Enchantment effects do not decode as vanilla enchantment effect components: "
					+ decoded.error().get().message());
		}
		return decoded.result().orElse(DataComponentMap.EMPTY);
	}

	private static HolderSet<Enchantment> exclusiveSet(Registry<Enchantment> registry, List<String> entries,
			Map<String, Integer> slotsByContentName, Consumer<String> problems) {
		List<HolderSet<Enchantment>> sets = new ArrayList<>();
		List<Holder<Enchantment>> direct = new ArrayList<>();
		for (String entry : entries) {
			boolean tag = entry.startsWith("#");
			Identifier id = Identifier.tryParse(tag ? entry.substring(1) : entry);
			if (id == null) {
				problems.accept("exclusiveWith entry '" + entry + "' is not an id");
				continue;
			}
			if (tag) {
				var named = registry.get(TagKey.create(Registries.ENCHANTMENT, id));
				if (named.isEmpty()) problems.accept("Unknown enchantment tag #" + id + " in exclusiveWith");
				else sets.add(named.get());
			} else if (id.getNamespace().equals(LittleChemistry.MOD_ID)) {
				Integer slot = slotsByContentName.get(id.getPath());
				if (slot == null) {
					problems.accept("exclusiveWith names little_chemistry:" + id.getPath()
							+ ", which is not a generated enchantment tome in this world");
				} else registry.get(KEYS.get(slot)).ifPresent(direct::add);
			} else {
				var holder = registry.get(ResourceKey.create(Registries.ENCHANTMENT, id));
				if (holder.isEmpty()) problems.accept("Unknown enchantment " + id + " in exclusiveWith");
				else direct.add(holder.get());
			}
		}
		if (sets.size() == 1 && direct.isEmpty()) return sets.getFirst();
		Set<Holder<Enchantment>> union = new LinkedHashSet<>(direct);
		for (HolderSet<Enchantment> set : sets) for (Holder<Enchantment> holder : set) union.add(holder);
		return HolderSet.direct(List.copyOf(union));
	}

	/** Vanilla enchantment tags a definition joins. */
	static Set<TagKey<Enchantment>> tagsOf(DynamicEnchantmentSpec spec) {
		Set<TagKey<Enchantment>> tags = new LinkedHashSet<>();
		if (spec.enchantingTable() && !spec.treasure()) {
			tags.add(EnchantmentTags.NON_TREASURE);
			tags.add(EnchantmentTags.IN_ENCHANTING_TABLE);
			tags.add(EnchantmentTags.ON_MOB_SPAWN_EQUIPMENT);
			tags.add(EnchantmentTags.ON_TRADED_EQUIPMENT);
		}
		if (spec.treasure()) {
			tags.add(EnchantmentTags.TREASURE);
			tags.add(EnchantmentTags.DOUBLE_TRADE_PRICE);
		}
		if (spec.tradeable()) tags.add(EnchantmentTags.TRADEABLE);
		if (spec.randomLoot()) tags.add(EnchantmentTags.ON_RANDOM_LOOT);
		if (spec.curse()) tags.add(EnchantmentTags.CURSE);
		for (String tag : spec.tags()) {
			Identifier id = Identifier.tryParse(tag);
			if (id != null) tags.add(TagKey.create(Registries.ENCHANTMENT, id));
		}
		return tags;
	}

	/** Whether a stack is a generated enchantment tome (an enchanted book of its own enchantment). */
	public static boolean isTome(ItemStack stack) {
		if (DynamicContentObjects.CONTENT_ID == null || !stack.has(DynamicContentObjects.CONTENT_ID)) return false;
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		return definition != null && definition.enchantment() != null;
	}

	/** Gives a new tome stack its stored enchantment and glint. */
	public static void decorateTome(DynamicContentDefinition definition, ItemStack stack) {
		DynamicEnchantmentSpec spec = definition.enchantment();
		if (spec == null || spec.slot() < 0) return;
		stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		Holder<Enchantment> holder = carrierHolder(spec.slot());
		if (holder == null) return;
		ItemEnchantments.Mutable stored = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		stored.set(holder, spec.bookLevel());
		stack.set(DataComponents.STORED_ENCHANTMENTS, stored.toImmutable());
	}

	/** The carrier holder of this thread's side (server thread: the server's registry; otherwise the client's). */
	private static @Nullable Holder<Enchantment> carrierHolder(int slot) {
		MinecraftServer currentServer = server;
		ClientTarget currentClient = client;
		RegistryAccess access = null;
		if (currentServer != null && (currentClient == null || !currentClient.isSameThread())) {
			access = currentServer.registryAccess();
		} else if (currentClient != null) {
			access = currentClient.registryAccess();
		}
		if (access == null) return null;
		return access.lookupOrThrow(Registries.ENCHANTMENT).get(KEYS.get(slot)).orElse(null);
	}

	/** Removes freed carriers from every loaded stack so a later reuse of the slot cannot surface on them. */
	public static void stripLoaded(MinecraftServer target, Collection<Integer> slots) {
		Set<Integer> freed = Set.copyOf(slots);
		int stripped = 0;
		for (ServerPlayer player : target.getPlayerList().getPlayers()) {
			var inventory = player.getInventory();
			for (int index = 0; index < inventory.getContainerSize(); index++) {
				if (strip(inventory.getItem(index), freed)) stripped++;
			}
			for (var slot : player.containerMenu.slots) if (strip(slot.getItem(), freed)) stripped++;
			if (strip(player.containerMenu.getCarried(), freed)) stripped++;
			player.containerMenu.broadcastChanges();
		}
		for (ServerPlayer player : target.getPlayerList().getPlayers()) {
			stripped += stripContainersAround(player.level(), player.chunkPosition(), target.getPlayerList().getViewDistance() + 1, freed);
		}
		for (ServerLevel level : target.getAllLevels()) {
			for (var entity : level.getAllEntities()) {
				if (entity instanceof ItemEntity item && strip(item.getItem(), freed)) {
					item.setItem(item.getItem().copy());
					stripped++;
				}
				if (entity instanceof LivingEntity living && !(entity instanceof ServerPlayer)) {
					for (EquipmentSlot slot : EquipmentSlot.VALUES) {
						if (strip(living.getItemBySlot(slot), freed)) stripped++;
					}
				}
			}
		}
		if (stripped > 0) LOGGER.info("Removed deleted generated enchantments from {} loaded stacks", stripped);
	}

	/** Strips containers (chests, barrels, hoppers, ...) in the chunks already loaded around one player. */
	private static int stripContainersAround(ServerLevel level, net.minecraft.world.level.ChunkPos center, int radius,
			Set<Integer> freed) {
		int stripped = 0;
		for (int x = center.x() - radius; x <= center.x() + radius; x++) {
			for (int z = center.z() - radius; z <= center.z() + radius; z++) {
				var chunk = level.getChunkSource().getChunkNow(x, z);
				if (chunk == null) continue;
				for (var blockEntity : chunk.getBlockEntities().values()) {
					if (!(blockEntity instanceof net.minecraft.world.Container container)) continue;
					boolean changed = false;
					for (int index = 0; index < container.getContainerSize(); index++) {
						if (strip(container.getItem(index), freed)) {
							stripped++;
							changed = true;
						}
					}
					if (changed) blockEntity.setChanged();
				}
			}
		}
		return stripped;
	}

	static boolean strip(ItemStack stack, Set<Integer> slots) {
		if (stack.isEmpty()) return false;
		boolean changed = false;
		for (DataComponentType<ItemEnchantments> type : List.of(DataComponents.ENCHANTMENTS, DataComponents.STORED_ENCHANTMENTS)) {
			ItemEnchantments enchantments = stack.get(type);
			if (enchantments == null || enchantments.isEmpty()) continue;
			boolean any = false;
			for (Holder<Enchantment> holder : enchantments.keySet()) any |= slots.contains(slotOf(holder));
			if (!any) continue;
			ItemEnchantments.Mutable mutable = new ItemEnchantments.Mutable(enchantments);
			mutable.removeIf(holder -> slots.contains(slotOf(holder)));
			stack.set(type, mutable.toImmutable());
			changed = true;
		}
		return changed;
	}

	/** Per-side binding state: which registry it bound, the carriers' datapack values, and the current bindings. */
	private static final class Side {
		private final String name;
		private @Nullable Registry<Enchantment> registry;
		private final Enchantment[] originals = new Enchantment[DynamicEnchantmentSpec.SLOTS];
		/** Built value per slot and the inputs it was built from, so a catalog change rebuilds only changed carriers. */
		private final Enchantment[] built = new Enchantment[DynamicEnchantmentSpec.SLOTS];
		private final Object[] builtFrom = new Object[DynamicEnchantmentSpec.SLOTS];
		volatile Map<Enchantment, Binding> byValue = Map.of();
		private boolean warnedMissing;

		Side(String name) {
			this.name = name;
		}

		synchronized void reset() {
			registry = null;
			byValue = Map.of();
			java.util.Arrays.fill(originals, null);
			java.util.Arrays.fill(built, null);
			java.util.Arrays.fill(builtFrom, null);
		}

		synchronized void apply(RegistryAccess access, List<DynamicContentDefinition> definitions,
				@Nullable MinecraftServer owner) {
			long started = System.nanoTime();
			Registry<Enchantment> current = access.lookupOrThrow(Registries.ENCHANTMENT);
			if (current != registry) {
				reset();
				registry = current;
				for (int slot = 0; slot < DynamicEnchantmentSpec.SLOTS; slot++) {
					originals[slot] = current.get(KEYS.get(slot)).map(Holder.Reference::value).orElse(null);
				}
				if (originals[0] == null && !warnedMissing) {
					warnedMissing = true;
					LOGGER.error("The {} enchantment registry has no Little Chemistry carriers; "
							+ "generated enchantments are unavailable (is the mod's datapack disabled?)", name);
				}
			}
			if (originals[0] == null) return;
			Map<String, Integer> slotsByName = new HashMap<>();
			for (DynamicContentDefinition definition : definitions) {
				slotsByName.put(definition.name(), definition.enchantment().slot());
			}
			var items = access.lookupOrThrow(Registries.ITEM);
			Map<Enchantment, Binding> nextByValue = new IdentityHashMap<>();
			Enchantment[] values = new Enchantment[DynamicEnchantmentSpec.SLOTS];
			Map<TagKey<Enchantment>, List<Holder<Enchantment>>> membership = new HashMap<>();
			for (DynamicContentDefinition definition : definitions) {
				DynamicEnchantmentSpec spec = definition.enchantment();
				Holder.Reference<Enchantment> holder = current.get(KEYS.get(spec.slot())).orElse(null);
				if (holder == null) continue;
				Consumer<String> problems = problem -> LOGGER.warn(
						"Generated enchantment {} ({}): {}", spec.name(), definition.name(), problem);
				List<Object> inputs = buildInputs(spec, slotsByName);
				Enchantment value = built[spec.slot()] != null && inputs.equals(builtFrom[spec.slot()])
						? built[spec.slot()] : build(access, spec, slotsByName, problems);
				built[spec.slot()] = value;
				builtFrom[spec.slot()] = inputs;
				values[spec.slot()] = value;
				DynamicEnchantmentTargets supported = DynamicEnchantmentTargets.resolve(spec.supportedItems(), items, problem -> { });
				DynamicEnchantmentTargets primary = spec.primaryItems().isEmpty() ? supported
						: DynamicEnchantmentTargets.resolve(spec.primaryItems(), items, problem -> { });
				nextByValue.put(value, new Binding(spec.slot(), definition, spec, supported, primary));
				for (TagKey<Enchantment> tag : tagsOf(spec)) membership.computeIfAbsent(tag, key -> new ArrayList<>()).add(holder);
			}
			List<Holder.Reference<Enchantment>> swapped = new ArrayList<>();
			for (int slot = 0; slot < DynamicEnchantmentSpec.SLOTS; slot++) {
				if (values[slot] == null) {
					built[slot] = null;
					builtFrom[slot] = null;
				}
				Enchantment next = values[slot] != null ? values[slot] : originals[slot];
				Holder.Reference<Enchantment> holder = current.get(KEYS.get(slot)).orElse(null);
				if (holder != null && next != null && holder.value() != next) swapped.add(holder);
			}
			// Tag membership follows each carrier's spec, so with no carrier swapped it is unchanged too.
			if (swapped.isEmpty()) {
				byValue = nextByValue;
				return;
			}
			Set<Integer> swappedSlots = new HashSet<>();
			for (Holder.Reference<Enchantment> holder : swapped) swappedSlots.add(slotOf(holder));
			List<Runnable> reapply = owner == null ? List.of() : detachAttributes(owner, swappedSlots);
			for (Holder.Reference<Enchantment> holder : swapped) {
				int slot = slotOf(holder);
				swap(current, holder, values[slot] != null ? values[slot] : originals[slot]);
			}
			rebindTags(current, membership);
			byValue = nextByValue;
			reapply.forEach(Runnable::run);
			LOGGER.info("Bound {} generated enchantments on the {} ({} carriers changed) in {} ms",
					definitions.size(), name, swapped.size(), (System.nanoTime() - started) / 1_000_000);
		}
	}

	/** What a carrier's built value depends on: its spec and the carriers its generated exclusives are bound to. */
	static List<Object> buildInputs(DynamicEnchantmentSpec spec, Map<String, Integer> slotsByName) {
		List<Object> inputs = new ArrayList<>();
		inputs.add(spec);
		for (String entry : spec.exclusiveWith()) {
			if (!entry.startsWith(LittleChemistry.MOD_ID + ":")) continue;
			inputs.add(entry);
			inputs.add(Objects.requireNonNullElse(slotsByName.get(entry.substring(LittleChemistry.MOD_ID.length() + 1)), -1));
		}
		return inputs;
	}

	private static void swap(Registry<Enchantment> registry, Holder.Reference<Enchantment> holder, Enchantment next) {
		RegistryRebinding.swapValue(registry, holder, next);
	}

	private static void rebindTags(Registry<Enchantment> registry, Map<TagKey<Enchantment>, List<Holder<Enchantment>>> membership) {
		Set<TagKey<Enchantment>> seen = new HashSet<>();
		registry.getTags().forEach(named -> {
			seen.add(named.key());
			List<Holder<Enchantment>> contents = new ArrayList<>();
			boolean hadCarrier = false;
			for (Holder<Enchantment> holder : named) {
				if (slotOf(holder) >= 0) hadCarrier = true;
				else contents.add(holder);
			}
			List<Holder<Enchantment>> added = membership.getOrDefault(named.key(), List.of());
			if (!hadCarrier && added.isEmpty()) return;
			contents.addAll(added);
			RegistryRebinding.bindTag(named, contents);
		});
		for (TagKey<Enchantment> tag : membership.keySet()) {
			if (!seen.contains(tag)) LOGGER.warn("Enchantment tag #{} does not exist; skipped", tag.location());
		}
		RegistryRebinding.refreshHolderTags(registry);
	}

	/**
	 * Removes the attribute and location effects of carriers about to change from players wearing them, and returns
	 * the work that re-adds them with the new values (vanilla only refreshes these on equipment changes).
	 */
	private static List<Runnable> detachAttributes(MinecraftServer owner, Set<Integer> slots) {
		List<Runnable> reapply = new ArrayList<>();
		for (ServerPlayer player : owner.getPlayerList().getPlayers()) {
			for (EquipmentSlot slot : EquipmentSlot.VALUES) {
				ItemStack stack = player.getItemBySlot(slot);
				ItemEnchantments enchantments = stack.get(DataComponents.ENCHANTMENTS);
				if (enchantments == null || enchantments.isEmpty()) continue;
				boolean affected = false;
				for (Holder<Enchantment> holder : enchantments.keySet()) affected |= slots.contains(slotOf(holder));
				if (!affected) continue;
				EnchantmentHelper.forEachModifier(stack, slot, (attribute, modifier) -> {
					AttributeInstance instance = player.getAttributes().getInstance(attribute);
					if (instance != null) instance.removeModifier(modifier.id());
				});
				EnchantmentHelper.stopLocationBasedEffects(stack, player, slot);
				reapply.add(() -> {
					EnchantmentHelper.forEachModifier(stack, slot, (attribute, modifier) -> {
						AttributeInstance instance = player.getAttributes().getInstance(attribute);
						if (instance != null) {
							instance.removeModifier(modifier.id());
							instance.addTransientModifier(modifier);
						}
					});
					EnchantmentHelper.runLocationChangedEffects(player.level(), stack, player, slot);
				});
			}
		}
		return reapply;
	}

	/** Content names of bound tomes to slots, from this process's catalog (for verify). */
	public static Map<String, Integer> catalogSlots() {
		Map<String, Integer> slots = new HashMap<>();
		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
			if (definition.enchantment() != null) slots.put(definition.name(), definition.enchantment().slot());
		}
		return slots;
	}
}
