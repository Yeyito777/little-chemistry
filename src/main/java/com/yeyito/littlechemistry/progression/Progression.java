package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * What behavior code and live features call to drive progression. Quests and advancements are named
 * {@code "<content>/<id>"} (e.g. {@code "gem_satchel/first_cut"}); the overloads taking a definition use that
 * definition's own name. Every method is server-side; on a client (or with a non-server player) it does nothing and
 * returns false.
 */
public final class Progression {
	private Progression() {
	}

	/** Starts a quest for the player (any start mode); false if unknown, already started, or its requirements are open. */
	public static boolean startQuest(Player player, String quest) {
		if (!(player instanceof ServerPlayer serverPlayer)) return false;
		ProgressionIndex.QuestEntry entry = ProgressionIndex.current().quests().get(quest);
		PlayerProgress state = ProgressionPlayers.state(serverPlayer);
		if (entry == null || !ProgressionPlayers.requirementsMet(state, entry)) return false;
		return ProgressionPlayers.start(serverPlayer, state, entry);
	}

	public static boolean startQuest(Player player, DynamicContentDefinition definition, String questId) {
		return startQuest(player, definition.name() + "/" + questId);
	}

	/** Completes a started (or not yet started) quest now, paying its rewards. */
	public static boolean completeQuest(Player player, String quest) {
		if (!(player instanceof ServerPlayer serverPlayer)) return false;
		ProgressionIndex.QuestEntry entry = ProgressionIndex.current().quests().get(quest);
		if (entry == null || isQuestComplete(player, quest)) return false;
		ProgressionPlayers.complete(serverPlayer, ProgressionPlayers.state(serverPlayer), entry);
		return true;
	}

	public static boolean completeQuest(Player player, DynamicContentDefinition definition, String questId) {
		return completeQuest(player, definition.name() + "/" + questId);
	}

	public static boolean isQuestActive(Player player, String quest) {
		if (!(player instanceof ServerPlayer serverPlayer)) return false;
		PlayerProgress.Quest state = ProgressionPlayers.state(serverPlayer).quests.get(quest);
		return state != null && !state.complete;
	}

	public static boolean isQuestComplete(Player player, String quest) {
		if (!(player instanceof ServerPlayer serverPlayer)) return false;
		PlayerProgress.Quest state = ProgressionPlayers.state(serverPlayer).quests.get(quest);
		return state != null && state.complete;
	}

	/** Advances every started quest objective and advancement trigger declared as {@code custom(id, n)} by amount. */
	public static void progress(Player player, String customId, int amount) {
		if (player instanceof ServerPlayer serverPlayer && amount > 0) ProgressionPlayers.custom(serverPlayer, customId, amount);
	}

	/** Awards an invented advancement ({@code "<content>/<id>"}); true when newly earned. */
	public static boolean award(Player player, String advancement) {
		if (!(player instanceof ServerPlayer serverPlayer)) return false;
		int slash = advancement.indexOf('/');
		if (slash <= 0) return false;
		ProgressionIndex.AdvancementEntry entry = ProgressionIndex.current().advancements().get(
				ProgressionIndex.advancementId(advancement.substring(0, slash), advancement.substring(slash + 1)));
		return entry != null && ProgressionAdvancements.award(serverPlayer, entry);
	}

	public static boolean award(Player player, DynamicContentDefinition definition, String advancementId) {
		return award(player, definition.name() + "/" + advancementId);
	}

	public static boolean hasAdvancement(Player player, String advancement) {
		if (!(player instanceof ServerPlayer serverPlayer)) return false;
		int slash = advancement.indexOf('/');
		return slash > 0 && ProgressionAdvancements.has(serverPlayer,
				ProgressionIndex.advancementId(advancement.substring(0, slash), advancement.substring(slash + 1)));
	}

	/** Opens the player's quest log, showing {@code focusQuest} ("" for the first active quest). */
	public static void openQuestLog(Player player, String focusQuest) {
		if (player instanceof ServerPlayer serverPlayer) {
			ProgressionPlayers.sync(serverPlayer, ProgressionPlayers.state(serverPlayer), true, focusQuest == null ? "" : focusQuest);
		}
	}

	public static void openQuestLog(Player player) {
		openQuestLog(player, "");
	}
}
