package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.network.QuestStatePayload;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The server engine for quests and counted advancement triggers: it hears the game's events (inventory changes,
 * crafts, kills, item use, block placement, trades, location every second, and behavior code), advances matching
 * objectives for the acting player, starts and completes quests, pays rewards, and syncs each player's quest log to
 * their client. Inventory checks are coalesced to once per tick per player and every listener list is empty (and
 * skipped) while no invention defines progression.
 */
public final class ProgressionPlayers {
	public static final AttachmentType<PlayerProgress> STATE = AttachmentRegistry.<PlayerProgress>builder()
			.persistent(PlayerProgress.CODEC)
			.copyOnDeath()
			.initializer(PlayerProgress::new)
			.buildAndRegister(Engine.id("progression"));
	private static final Set<ServerPlayer> INVENTORY_DIRTY = new LinkedHashSet<>();
	private static volatile MinecraftServer server;

	private ProgressionPlayers() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(QuestStatePayload.TYPE, QuestStatePayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(com.yeyito.littlechemistry.network.PersonalQuestsPayload.TYPE,
				com.yeyito.littlechemistry.network.PersonalQuestsPayload.CODEC);
		ProgressionIndex.onChange(ProgressionPlayers::catalogChanged);
		ServerLifecycleEvents.SERVER_STARTED.register(started -> {
			server = started;
			started.execute(() -> refreshAll(started));
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			server = null;
			ProgressionAdvancements.forget();
			InventedProfessions.clearClaims();
			INVENTORY_DIRTY.clear();
		});
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((reloaded, resources, success) -> ProgressionAdvancements.apply(reloaded));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, joined) -> joined.execute(() -> {
			ServerPlayer player = handler.getPlayer();
			refresh(player);
			INVENTORY_DIRTY.add(player);
			state(player).dirty = true;
		}));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, stopped) -> INVENTORY_DIRTY.remove(handler.getPlayer()));
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> state(newPlayer).dirty = true);
		ServerTickEvents.END_SERVER_TICK.register(ProgressionPlayers::tick);
		ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register((level, killer, killed, source) -> {
			if (killer instanceof ServerPlayer player) {
				event(player, DynamicObjectiveKind.KILL,
						listener -> ProgressionRefs.matchesEntity(killed, listener.objective().target(), listener.owner()), 1);
			}
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (player instanceof ServerPlayer serverPlayer) used(serverPlayer, player.getItemInHand(hand));
			return InteractionResult.PASS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player instanceof ServerPlayer serverPlayer) used(serverPlayer, player.getItemInHand(hand));
			return InteractionResult.PASS;
		});
	}

	public static PlayerProgress state(ServerPlayer player) {
		return player.getAttachedOrCreate(STATE);
	}

	private static void catalogChanged() {
		MinecraftServer current = server;
		DynamicContentManager manager = DynamicContentManager.active();
		if (current == null && manager != null) current = manager.server();
		if (current == null) return;
		MinecraftServer target = current;
		target.execute(() -> refreshAll(target));
	}

	private static void refreshAll(MinecraftServer target) {
		ProgressionAdvancements.apply(target);
		for (ServerPlayer player : target.getPlayerList().getPlayers()) {
			refresh(player);
			INVENTORY_DIRTY.add(player);
		}
	}

	/** Drops deleted quests and counters, then starts every quest whose time has come. */
	static void refresh(ServerPlayer player) {
		ProgressionIndex index = ProgressionIndex.current();
		PlayerProgress state = state(player);
		if (state.quests.keySet().removeIf(key -> !index.quests().containsKey(key) && !state.personal.containsKey(key))) {
			state.dirty = true;
		}
		long today = Math.floorDiv(player.level().getOverworldClockTime(), 24000L);
		for (String title : PersonalQuests.expire(player, today)) {
			player.sendSystemMessage(Component.literal("Quest expired: ").withStyle(ChatFormatting.GRAY)
					.append(Component.literal(title).withStyle(ChatFormatting.WHITE)));
		}
		state.counters.keySet().removeIf(key -> !index.advancements().containsKey(Identifier.tryParse(key)));
		startAvailable(player, state, index);
	}

	private static void startAvailable(ServerPlayer player, PlayerProgress state, ProgressionIndex index) {
		boolean started = true;
		while (started) {
			started = false;
			for (ProgressionIndex.QuestEntry entry : index.quests().values()) {
				if (state.quests.containsKey(entry.key()) || entry.quest().start() != DynamicQuestStart.AUTO) continue;
				if (!requirementsMet(state, entry)) continue;
				start(player, state, entry);
				started = true;
			}
		}
	}

	static boolean requirementsMet(PlayerProgress state, ProgressionIndex.QuestEntry entry) {
		for (String required : entry.requires()) {
			PlayerProgress.Quest quest = state.quests.get(required);
			if (quest == null || !quest.complete) return false;
		}
		return true;
	}

	static boolean start(ServerPlayer player, PlayerProgress state, ProgressionIndex.QuestEntry entry) {
		if (state.quests.containsKey(entry.key())) return false;
		state.quests.put(entry.key(), new PlayerProgress.Quest(entry.quest().objectives().size()));
		state.dirty = true;
		player.sendSystemMessage(Component.literal("New quest: ").withStyle(ChatFormatting.GOLD)
				.append(Component.literal(entry.quest().title()).withStyle(ChatFormatting.YELLOW)));
		player.level().playSound(null, player.blockPosition(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1F, 1F);
		INVENTORY_DIRTY.add(player);
		return true;
	}

	private static void tick(MinecraftServer current) {
		server = current;
		ProgressionIndex index = ProgressionIndex.current();
		if (!INVENTORY_DIRTY.isEmpty()) {
			List<ServerPlayer> players = new ArrayList<>(INVENTORY_DIRTY);
			INVENTORY_DIRTY.clear();
			for (ServerPlayer player : players) if (!player.isRemoved()) inventory(player, index);
		}
		boolean second = current.getTickCount() % 20 == 0;
		boolean visits = second && !index.listeners(DynamicObjectiveKind.VISIT).isEmpty();
		for (ServerPlayer player : current.getPlayerList().getPlayers()) {
			PlayerProgress state = player.getAttached(STATE);
			if (visits || second && !PersonalQuests.listeners(state, DynamicObjectiveKind.VISIT).isEmpty()) visit(player, index);
			if (state != null && state.dirty) sync(player, state, false, "");
		}
	}

	/** An inventory slot changed (vanilla's inventory_changed trigger); evaluated at the end of the tick. */
	public static void inventoryChanged(ServerPlayer player) {
		ProgressionIndex index = ProgressionIndex.current();
		if (index.listeners(DynamicObjectiveKind.OBTAIN).isEmpty() && index.obtainStarts().isEmpty()
				&& PersonalQuests.listeners(player.getAttached(STATE), DynamicObjectiveKind.OBTAIN).isEmpty()) return;
		INVENTORY_DIRTY.add(player);
	}

	private static void inventory(ServerPlayer player, ProgressionIndex index) {
		PlayerProgress state = state(player);
		for (String key : index.obtainStarts()) {
			ProgressionIndex.QuestEntry entry = index.quests().get(key);
			if (entry == null || state.quests.containsKey(key) || !requirementsMet(state, entry)) continue;
			if (count(player, "self", entry.owner()) > 0) start(player, state, entry);
		}
		for (ProgressionIndex.Listener listener : withPersonal(index.listeners(DynamicObjectiveKind.OBTAIN), state,
				DynamicObjectiveKind.OBTAIN)) {
			if (listener.advancement() != null) {
				if (ProgressionAdvancements.has(player, listener.advancement().id())) continue;
				if (count(player, listener.objective().target(), listener.owner()) >= listener.objective().count()) {
					ProgressionAdvancements.award(player, listener.advancement());
				}
				continue;
			}
			PlayerProgress.Quest quest = state.quests.get(listener.quest().key());
			if (quest == null || quest.complete) continue;
			int have = Math.min(listener.objective().count(), count(player, listener.objective().target(), listener.owner()));
			if (quest.count(listener.index()) != have) {
				quest.set(listener.index(), have);
				state.dirty = true;
			}
			maybeComplete(player, state, listener.quest());
		}
	}

	static int count(ServerPlayer player, String target, String owner) {
		Inventory inventory = player.getInventory();
		int total = 0;
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (ProgressionRefs.matchesItem(stack, target, owner)) total += stack.getCount();
		}
		return total;
	}

	private static void visit(ServerPlayer player, ProgressionIndex index) {
		ServerLevel level = player.level();
		BlockPos pos = player.blockPosition();
		PlayerProgress state = state(player);
		for (ProgressionIndex.Listener listener : withPersonal(index.listeners(DynamicObjectiveKind.VISIT), state,
				DynamicObjectiveKind.VISIT)) {
			if (!pending(player, state, listener)) continue;
			if (at(level, pos, listener.objective())) advance(player, state, listener, 1);
		}
	}

	static boolean at(ServerLevel level, BlockPos pos, DynamicObjective objective) {
		String target = objective.visitTarget();
		return switch (objective.visitScope()) {
			case "dimension" -> level.dimension().identifier().toString().equals(target);
			case "biome" -> ProgressionLoot.biomeMatches(level.getBiome(pos), target);
			case "structure" -> {
				Identifier id = Identifier.tryParse(target);
				Structure structure = id == null ? null
						: level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(id);
				yield structure != null && level.structureManager().getStructureWithPieceAt(pos.getX(), pos.getY(), pos.getZ(), structure).isValid();
			}
			default -> false;
		};
	}

	private static void used(ServerPlayer player, ItemStack stack) {
		if (stack.isEmpty()) return;
		event(player, DynamicObjectiveKind.USE,
				listener -> ProgressionRefs.matchesItem(stack, listener.objective().target(), listener.owner()), 1);
	}

	public static void crafted(ServerPlayer player, ItemStack stack, int amount) {
		event(player, DynamicObjectiveKind.CRAFT,
				listener -> ProgressionRefs.matchesItem(stack, listener.objective().target(), listener.owner()), Math.max(1, amount));
	}

	public static void placed(ServerPlayer player, ItemStack stack) {
		event(player, DynamicObjectiveKind.PLACE,
				listener -> ProgressionRefs.matchesItem(stack, listener.objective().target(), listener.owner()), 1);
	}

	public static void traded(ServerPlayer player, MerchantOffer offer) {
		ItemStack result = offer.getResult();
		ItemStack costA = offer.getItemCostA().itemStack();
		ItemStack costB = offer.getItemCostB().map(cost -> cost.itemStack()).orElse(ItemStack.EMPTY);
		event(player, DynamicObjectiveKind.TRADE, listener -> {
			String target = listener.objective().target();
			return target.equals("any") || ProgressionRefs.matchesItem(result, target, listener.owner())
					|| ProgressionRefs.matchesItem(costA, target, listener.owner())
					|| ProgressionRefs.matchesItem(costB, target, listener.owner());
		}, 1);
	}

	public static void custom(ServerPlayer player, String id, int amount) {
		event(player, DynamicObjectiveKind.CUSTOM, listener -> listener.objective().target().equals(id), amount);
	}

	static void event(ServerPlayer player, DynamicObjectiveKind kind, Predicate<ProgressionIndex.Listener> match, int amount) {
		List<ProgressionIndex.Listener> listeners = withPersonal(ProgressionIndex.current().listeners(kind),
				player.getAttached(STATE), kind);
		if (listeners.isEmpty()) return;
		PlayerProgress state = state(player);
		for (ProgressionIndex.Listener listener : listeners) {
			if (!pending(player, state, listener) || !match.test(listener)) continue;
			advance(player, state, listener, amount);
		}
	}

	/** The catalog's listeners plus the player's own personal-quest listeners of the same kind. */
	private static List<ProgressionIndex.Listener> withPersonal(List<ProgressionIndex.Listener> listeners,
			@Nullable PlayerProgress state, DynamicObjectiveKind kind) {
		List<ProgressionIndex.Listener> personal = PersonalQuests.listeners(state, kind);
		if (personal.isEmpty()) return listeners;
		if (listeners.isEmpty()) return personal;
		List<ProgressionIndex.Listener> all = new ArrayList<>(listeners);
		all.addAll(personal);
		return all;
	}

	private static boolean pending(ServerPlayer player, PlayerProgress state, ProgressionIndex.Listener listener) {
		if (listener.advancement() != null) return !ProgressionAdvancements.has(player, listener.advancement().id());
		PlayerProgress.Quest quest = state.quests.get(listener.quest().key());
		return quest != null && !quest.complete && quest.count(listener.index()) < listener.objective().count();
	}

	private static void advance(ServerPlayer player, PlayerProgress state, ProgressionIndex.Listener listener, int amount) {
		int needed = listener.objective().count();
		if (listener.advancement() != null) {
			String key = listener.advancement().id().toString();
			int reached = needed <= 1 ? needed : state.counters.merge(key, amount, Integer::sum);
			if (reached >= needed && ProgressionAdvancements.award(player, listener.advancement())) state.counters.remove(key);
			return;
		}
		PlayerProgress.Quest quest = state.quests.get(listener.quest().key());
		quest.set(listener.index(), Math.min(needed, quest.count(listener.index()) + amount));
		state.dirty = true;
		maybeComplete(player, state, listener.quest());
	}

	private static void maybeComplete(ServerPlayer player, PlayerProgress state, ProgressionIndex.QuestEntry entry) {
		PlayerProgress.Quest quest = state.quests.get(entry.key());
		if (quest == null || quest.complete) return;
		if (state.personal.containsKey(entry.key())) PersonalQuests.checkReady(player, state, entry);
		List<DynamicObjective> objectives = entry.quest().objectives();
		for (int index = 0; index < objectives.size(); index++) {
			DynamicObjective objective = objectives.get(index);
			int have = objective.kind() == DynamicObjectiveKind.OBTAIN
					? Math.min(objective.count(), count(player, objective.target(), entry.owner())) : quest.count(index);
			if (have < objective.count()) return;
		}
		complete(player, state, entry);
	}

	/** Marks the quest complete, takes delivered items, pays rewards, and starts what it unlocks. */
	static void complete(ServerPlayer player, PlayerProgress state, ProgressionIndex.QuestEntry entry) {
		PlayerProgress.Quest quest = state.quests.computeIfAbsent(entry.key(),
				ignored -> new PlayerProgress.Quest(entry.quest().objectives().size()));
		if (quest.complete) return;
		quest.complete = true;
		for (int index = 0; index < entry.quest().objectives().size(); index++) {
			quest.set(index, entry.quest().objectives().get(index).count());
		}
		state.dirty = true;
		if (entry.quest().consumeItems()) {
			for (DynamicObjective objective : entry.quest().objectives()) {
				if (objective.kind() == DynamicObjectiveKind.OBTAIN) take(player, objective.target(), entry.owner(), objective.count());
			}
		}
		for (DynamicReward reward : entry.quest().rewards()) give(player, reward, entry.owner());
		if (entry.quest().xp() > 0) player.giveExperiencePoints(entry.quest().xp());
		player.sendSystemMessage(Component.literal("Quest complete: ").withStyle(ChatFormatting.GREEN)
				.append(Component.literal(entry.quest().title()).withStyle(ChatFormatting.WHITE)));
		player.level().playSound(null, player.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.75F, 1.2F);
		if (!entry.quest().advancement().isEmpty()) {
			ProgressionIndex.AdvancementEntry advancement = ProgressionIndex.current().advancements()
					.get(ProgressionIndex.advancementId(entry.owner(), entry.quest().advancement()));
			if (advancement != null) ProgressionAdvancements.award(player, advancement);
		}
		startAvailable(player, state, ProgressionIndex.current());
	}

	private static void take(ServerPlayer player, String target, String owner, int amount) {
		Inventory inventory = player.getInventory();
		for (int slot = 0; slot < inventory.getContainerSize() && amount > 0; slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (!ProgressionRefs.matchesItem(stack, target, owner)) continue;
			int taken = Math.min(amount, stack.getCount());
			stack.shrink(taken);
			amount -= taken;
		}
		inventory.setChanged();
	}

	static void give(ServerPlayer player, DynamicReward reward, String owner) {
		int remaining = reward.count();
		while (remaining > 0) {
			ItemStack stack = ProgressionRefs.stack(reward.item(), owner, remaining);
			if (stack.isEmpty()) return;
			remaining -= stack.getCount();
			if (!player.getInventory().add(stack)) player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
	}

	static void sync(ServerPlayer player, PlayerProgress state, boolean open, String focus) {
		state.dirty = false;
		if (!PersonalQuests.offered()) return;  // no host offers quests: no quest log to fill or open
		if (!ServerPlayNetworking.canSend(player, QuestStatePayload.TYPE)) return;
		ProgressionIndex index = ProgressionIndex.current();
		PersonalQuests.sync(player, state);
		List<QuestStatePayload.Entry> entries = new ArrayList<>();
		for (Map.Entry<String, PlayerProgress.Quest> entry : state.quests.entrySet()) {
			if (!index.quests().containsKey(entry.getKey()) && !state.personal.containsKey(entry.getKey())) continue;
			entries.add(new QuestStatePayload.Entry(entry.getKey(), entry.getValue().complete, entry.getValue().counts()));
		}
		ServerPlayNetworking.send(player, new QuestStatePayload(entries, open, focus));
	}

	static @Nullable MinecraftServer server() {
		return server;
	}

	static void markInventory(ServerPlayer player) {
		INVENTORY_DIRTY.add(player);
	}

}
