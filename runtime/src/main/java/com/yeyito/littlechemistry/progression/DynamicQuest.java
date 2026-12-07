package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.ArrayList;
import java.util.List;

/**
 * A quest in every player's quest log (opened with the Quest Log key, default L, or {@code Progression.openQuestLog}).
 * It starts per {@link DynamicQuestStart} once every quest in {@code requires} is complete (ids of this spec or
 * {@code content:<name>/<id>}), counts its objectives in order-free fashion, and completes when all are met: rewards
 * are given, {@code advancement} (an id of this spec) is awarded, and quests requiring it start. With
 * {@code consumesItems()} the obtain objectives' items are taken on completion (a delivery).
 */
public record DynamicQuest(String id, String title, String description, String icon, List<DynamicObjective> objectives,
		List<String> requires, DynamicQuestStart start, List<DynamicReward> rewards, int xp, String advancement,
		boolean consumeItems) {
	public static final int MAX_OBJECTIVES = 6;

	public DynamicQuest {
		id = ProgressionText.id(id, "Quest");
		title = ProgressionText.label(title, "Quest '" + id + "' title", 40);
		description = ProgressionText.optional(description, "Quest '" + id + "' description", 300);
		icon = ProgressionText.reference(icon == null || icon.isBlank() ? "self" : icon, "Quest icon", false);
		objectives = objectives == null ? List.of() : List.copyOf(objectives);
		if (objectives.size() > MAX_OBJECTIVES) ValidationProblems.report("Quest '" + id + "' has more than " + MAX_OBJECTIVES + " objectives");
		requires = requires == null ? List.of() : List.copyOf(requires);
		for (String required : requires) {
			if (!ProgressionText.ID.matcher(required).matches() && !required.matches("content:[a-z0-9_]+/[a-z][a-z0-9_]{0,31}")) {
				ValidationProblems.report("Quest '" + id + "' requires '" + required + "': use a quest id or content:<name>/<id>");
			}
		}
		if (requires.contains(id)) ValidationProblems.report("Quest '" + id + "' requires itself");
		start = start == null ? DynamicQuestStart.AUTO : start;
		rewards = rewards == null ? List.of() : List.copyOf(rewards);
		if (rewards.size() > 6) ValidationProblems.report("Quest '" + id + "' has more than 6 item rewards");
		ProgressionText.range(xp, 0, 10_000, "Quest xp");
		advancement = advancement == null ? "" : advancement.strip();
		if (!advancement.isEmpty()) ProgressionText.id(advancement, "Quest '" + id + "' advancement");
	}

	/** An AUTO quest with no objectives yet. */
	public static DynamicQuest of(String id, String title, String description) {
		return new DynamicQuest(id, title, description, "self", List.of(), List.of(), DynamicQuestStart.AUTO, List.of(), 0,
				"", false);
	}

	public DynamicQuest objective(DynamicObjective objective) {
		List<DynamicObjective> next = new ArrayList<>(objectives);
		next.add(objective);
		return new DynamicQuest(id, title, description, icon, next, requires, start, rewards, xp, advancement, consumeItems);
	}

	public DynamicQuest requires(String... quests) {
		List<String> next = new ArrayList<>(requires);
		next.addAll(List.of(quests));
		return new DynamicQuest(id, title, description, icon, objectives, next, start, rewards, xp, advancement, consumeItems);
	}

	public DynamicQuest startsWhen(DynamicQuestStart value) {
		return new DynamicQuest(id, title, description, icon, objectives, requires, value, rewards, xp, advancement, consumeItems);
	}

	public DynamicQuest withIcon(String item) {
		return new DynamicQuest(id, title, description, item, objectives, requires, start, rewards, xp, advancement, consumeItems);
	}

	public DynamicQuest withReward(String item, int count) {
		List<DynamicReward> next = new ArrayList<>(rewards);
		next.add(DynamicReward.of(item, count));
		return new DynamicQuest(id, title, description, icon, objectives, requires, start, next, xp, advancement, consumeItems);
	}

	public DynamicQuest withXp(int points) {
		return new DynamicQuest(id, title, description, icon, objectives, requires, start, rewards, points, advancement, consumeItems);
	}

	/** Awards this spec's advancement {@code advancementId} on completion. */
	public DynamicQuest withAdvancement(String advancementId) {
		return new DynamicQuest(id, title, description, icon, objectives, requires, start, rewards, xp, advancementId, consumeItems);
	}

	public DynamicQuest consumesItems() {
		return new DynamicQuest(id, title, description, icon, objectives, requires, start, rewards, xp, advancement, true);
	}
}
