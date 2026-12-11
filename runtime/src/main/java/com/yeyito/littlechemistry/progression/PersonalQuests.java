package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.network.PersonalQuestsPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Quests given to one player at runtime ({@link PersonalQuest}): stored in the player's {@link PlayerProgress}, counted
 * by {@link ProgressionPlayers} like catalog quests, shown in the quest log (the definitions travel in
 * {@link PersonalQuestsPayload}), and completed by {@link #turnIn} once every other objective is met. Server thread.
 */
public final class PersonalQuests {
	/** Target of the custom objective that only {@link #turnIn} meets: "return to the giver". */
	public static final String RETURN = "return_to_giver";
	/** Completed personal quests kept for the log; older ones are dropped. */
	public static final int KEEP_COMPLETED = 12;

	private PersonalQuests() {
	}

	/** Whether any host offers quests; without one, personal quests are inert (kept in the save, never counted). */
	static boolean offered() {
		return com.yeyito.littlechemistry.host.LcRuntime.offers(com.yeyito.littlechemistry.host.Capability.QUESTS);
	}

	/** One personal quest with the player's progress on it. */
	public record View(String key, PersonalQuest personal, boolean complete, int[] counts, boolean objectivesMet) {
	}

	/** Gives the quest under {@code key} and starts it; false when the key is taken. */
	public static boolean give(ServerPlayer player, String key, PersonalQuest personal) {
		if (!offered()) return false;
		PlayerProgress state = ProgressionPlayers.state(player);
		if (state.personal.containsKey(key) || state.quests.containsKey(key)) return false;
		state.personal.put(key, personal.toJson());
		state.personalCache = null;
		ProgressionIndex.QuestEntry entry = entry(key, personal);
		ProgressionPlayers.start(player, state, entry);
		state.dirty = true;
		return true;
	}

	/** Drops a personal quest (finished or not) from the player's log; false when there is none. */
	public static boolean remove(ServerPlayer player, String key) {
		PlayerProgress state = ProgressionPlayers.state(player);
		if (state.personal.remove(key) == null) return false;
		state.quests.remove(key);
		state.personalCache = null;
		state.dirty = true;
		return true;
	}

	/** Every personal quest of the player, open ones first. */
	public static List<View> list(ServerPlayer player) {
		PlayerProgress state = ProgressionPlayers.state(player);
		List<View> open = new ArrayList<>();
		List<View> done = new ArrayList<>();
		for (Map.Entry<String, PersonalQuest> entry : decoded(state).entrySet()) {
			PlayerProgress.Quest progress = state.quests.get(entry.getKey());
			boolean complete = progress != null && progress.complete;
			int[] counts = progress == null ? new int[0] : progress.counts();
			View view = new View(entry.getKey(), entry.getValue(), complete, counts,
					!complete && objectivesMet(player, state, entry.getKey(), entry.getValue()));
			(complete ? done : open).add(view);
		}
		open.addAll(done);
		return open;
	}

	/** Whether every objective but the return one is met now (obtain objectives count the inventory). */
	public static boolean objectivesMet(ServerPlayer player, String key) {
		PlayerProgress state = ProgressionPlayers.state(player);
		PersonalQuest personal = decoded(state).get(key);
		return personal != null && objectivesMet(player, state, key, personal);
	}

	private static boolean objectivesMet(ServerPlayer player, PlayerProgress state, String key, PersonalQuest personal) {
		PlayerProgress.Quest progress = state.quests.get(key);
		if (progress == null || progress.complete) return false;
		List<DynamicObjective> objectives = personal.quest().objectives();
		for (int index = 0; index < objectives.size(); index++) {
			DynamicObjective objective = objectives.get(index);
			if (isReturn(objective)) continue;
			int have = objective.kind() == DynamicObjectiveKind.OBTAIN
					? ProgressionPlayers.count(player, objective.target(), "") : progress.count(index);
			if (have < objective.count()) return false;
		}
		return true;
	}

	/**
	 * Turns a quest in: meets its return objective, which completes it through the engine (delivered items taken,
	 * rewards paid). False when it is not open or another objective is still unmet.
	 */
	public static boolean turnIn(ServerPlayer player, String key, long today) {
		PlayerProgress state = ProgressionPlayers.state(player);
		PersonalQuest personal = decoded(state).get(key);
		if (personal == null || !objectivesMet(player, state, key, personal)) return false;
		ProgressionIndex.QuestEntry entry = entry(key, personal);
		PlayerProgress.Quest progress = state.quests.get(key);
		List<DynamicObjective> objectives = personal.quest().objectives();
		for (int index = 0; index < objectives.size(); index++) {
			if (isReturn(objectives.get(index))) progress.set(index, objectives.get(index).count());
		}
		ProgressionPlayers.complete(player, state, entry);
		state.personal.put(key, personal.done(today).toJson());
		state.personalCache = null;
		pruneCompleted(state);
		state.dirty = true;
		return true;
	}

	/** Drops open quests past their expiry day; returns the titles dropped. */
	public static List<String> expire(ServerPlayer player, long today) {
		if (!offered()) return List.of();
		PlayerProgress state = ProgressionPlayers.state(player);
		List<String> dropped = new ArrayList<>();
		for (Map.Entry<String, PersonalQuest> entry : List.copyOf(decoded(state).entrySet())) {
			PersonalQuest personal = entry.getValue();
			PlayerProgress.Quest progress = state.quests.get(entry.getKey());
			boolean complete = progress != null && progress.complete;
			if (complete || personal.expiresDay() <= 0 || today <= personal.expiresDay()) continue;
			remove(player, entry.getKey());
			dropped.add(personal.quest().title());
		}
		return dropped;
	}

	static boolean isReturn(DynamicObjective objective) {
		return objective.kind() == DynamicObjectiveKind.CUSTOM && objective.target().equals(RETURN);
	}

	static ProgressionIndex.QuestEntry entry(String key, PersonalQuest personal) {
		return new ProgressionIndex.QuestEntry(key, "", personal.quest(), List.of());
	}

	private static void pruneCompleted(PlayerProgress state) {
		List<String> completed = new ArrayList<>();
		for (String key : state.personal.keySet()) {
			PlayerProgress.Quest progress = state.quests.get(key);
			if (progress != null && progress.complete) completed.add(key);
		}
		for (int index = 0; index < completed.size() - KEEP_COMPLETED; index++) {
			state.personal.remove(completed.get(index));
			state.quests.remove(completed.get(index));
		}
		state.personalCache = null;
	}

	// ---- engine side ----

	/** The decoded personal quests (cached until they change); unreadable entries are dropped. */
	static Map<String, PersonalQuest> decoded(PlayerProgress state) {
		Map<String, PersonalQuest> cache = state.personalCache;
		if (cache != null) return cache;
		cache = new LinkedHashMap<>();
		for (var iterator = state.personal.entrySet().iterator(); iterator.hasNext(); ) {
			var entry = iterator.next();
			try {
				cache.put(entry.getKey(), PersonalQuest.fromJson(entry.getValue()));
			} catch (RuntimeException unreadable) {
				LoggerFactory.getLogger("little_chemistry/progression").warn("Dropping unreadable personal quest {}: {}",
						entry.getKey(), unreadable.getMessage());
				iterator.remove();
				state.quests.remove(entry.getKey());
			}
		}
		state.personalCache = cache;
		state.personalListeners = null;
		return cache;
	}

	/** The open personal quests' objectives of {@code kind} (never the return objective) as engine listeners. */
	static List<ProgressionIndex.Listener> listeners(@Nullable PlayerProgress state, DynamicObjectiveKind kind) {
		if (state == null || state.personal.isEmpty() || !offered()) return List.of();
		Map<String, PersonalQuest> quests = decoded(state);
		EnumMap<DynamicObjectiveKind, List<ProgressionIndex.Listener>> byKind = state.personalListeners;
		if (byKind == null) {
			byKind = new EnumMap<>(DynamicObjectiveKind.class);
			for (Map.Entry<String, PersonalQuest> entry : quests.entrySet()) {
				ProgressionIndex.QuestEntry quest = entry(entry.getKey(), entry.getValue());
				List<DynamicObjective> objectives = entry.getValue().quest().objectives();
				for (int index = 0; index < objectives.size(); index++) {
					DynamicObjective objective = objectives.get(index);
					if (isReturn(objective)) continue;
					byKind.computeIfAbsent(objective.kind(), ignored -> new ArrayList<>())
							.add(new ProgressionIndex.Listener("", objective, null, quest, index));
				}
			}
			state.personalListeners = byKind;
		}
		List<ProgressionIndex.Listener> listeners = byKind.getOrDefault(kind, List.of());
		if (listeners.isEmpty()) return listeners;
		List<ProgressionIndex.Listener> open = new ArrayList<>(listeners.size());
		for (ProgressionIndex.Listener listener : listeners) {
			PlayerProgress.Quest progress = state.quests.get(listener.quest().key());
			if (progress != null && !progress.complete) open.add(listener);
		}
		return open;
	}

	/** Tells the player once when a personal quest's objectives are all met and it waits to be turned in. */
	static void checkReady(ServerPlayer player, PlayerProgress state, ProgressionIndex.QuestEntry entry) {
		PersonalQuest personal = decoded(state).get(entry.key());
		if (personal == null) return;
		boolean ready = objectivesMet(player, state, entry.key(), personal);
		if (ready && state.readyNotified.add(entry.key())) {
			player.sendSystemMessage(Component.literal("Quest ready: ").withStyle(ChatFormatting.GOLD)
					.append(Component.literal(entry.quest().title()).withStyle(ChatFormatting.YELLOW))
					.append(Component.literal(personal.giver().isEmpty() ? "" : " (return to " + personal.giver() + ")")
							.withStyle(ChatFormatting.GRAY)));
		} else if (!ready) {
			state.readyNotified.remove(entry.key());
		}
	}

	/** Sends the definitions of the player's personal quests (before the quest state that refers to them). */
	static void sync(ServerPlayer player, PlayerProgress state) {
		if (!offered()) return;
		if (!ServerPlayNetworking.canSend(player, PersonalQuestsPayload.TYPE)) return;
		List<PersonalQuestsPayload.Entry> entries = new ArrayList<>();
		for (Map.Entry<String, String> entry : state.personal.entrySet()) {
			entries.add(new PersonalQuestsPayload.Entry(entry.getKey(), entry.getValue()));
		}
		ServerPlayNetworking.send(player, new PersonalQuestsPayload(entries));
	}
}
