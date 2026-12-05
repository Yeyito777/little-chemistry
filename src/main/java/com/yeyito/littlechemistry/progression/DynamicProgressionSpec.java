package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How one invention plugs into Minecraft's progression and economy: villager and wandering-trader trades, an optional
 * invented profession, loot-table entries, advancements, and quests. Everything is data applied live: committing,
 * replacing, or deleting the content updates every villager, loot roll, advancement tab, and quest log without a
 * reload. See {@code reference/contracts/progression.md}.
 */
public record DynamicProgressionSpec(List<DynamicTrade> trades, DynamicProfession profession, List<DynamicLoot> loot,
		List<DynamicAdvancement> advancements, List<DynamicQuest> quests) {
	public static final int MAX_TRADES = 16;
	public static final int MAX_LOOT = 12;
	public static final int MAX_ADVANCEMENTS = 12;
	public static final int MAX_QUESTS = 16;

	public DynamicProgressionSpec {
		trades = trades == null ? List.of() : List.copyOf(trades);
		loot = loot == null ? List.of() : List.copyOf(loot);
		advancements = advancements == null ? List.of() : List.copyOf(advancements);
		quests = quests == null ? List.of() : List.copyOf(quests);
		if (trades.size() > MAX_TRADES) ValidationProblems.report("At most " + MAX_TRADES + " trades");
		if (loot.size() > MAX_LOOT) ValidationProblems.report("At most " + MAX_LOOT + " loot entries");
		if (advancements.size() > MAX_ADVANCEMENTS) ValidationProblems.report("At most " + MAX_ADVANCEMENTS + " advancements");
		if (quests.size() > MAX_QUESTS) ValidationProblems.report("At most " + MAX_QUESTS + " quests");
	}

	public static DynamicProgressionSpec create() {
		return new DynamicProgressionSpec(List.of(), null, List.of(), List.of(), List.of());
	}

	public DynamicProgressionSpec trade(DynamicTrade trade) {
		List<DynamicTrade> next = new ArrayList<>(trades);
		next.add(trade);
		return new DynamicProgressionSpec(next, profession, loot, advancements, quests);
	}

	public DynamicProgressionSpec profession(DynamicProfession value) {
		return new DynamicProgressionSpec(trades, value, loot, advancements, quests);
	}

	public DynamicProgressionSpec loot(DynamicLoot entry) {
		List<DynamicLoot> next = new ArrayList<>(loot);
		next.add(entry);
		return new DynamicProgressionSpec(trades, profession, next, advancements, quests);
	}

	public DynamicProgressionSpec advancement(DynamicAdvancement advancement) {
		List<DynamicAdvancement> next = new ArrayList<>(advancements);
		next.add(advancement);
		return new DynamicProgressionSpec(trades, profession, loot, next, quests);
	}

	public DynamicProgressionSpec quest(DynamicQuest quest) {
		List<DynamicQuest> next = new ArrayList<>(quests);
		next.add(quest);
		return new DynamicProgressionSpec(trades, profession, loot, advancements, next);
	}

	public boolean isEmpty() {
		return trades.isEmpty() && profession == null && loot.isEmpty() && advancements.isEmpty() && quests.isEmpty();
	}

	/**
	 * The whole-spec checks (ids, references between entries, chains, profession and its trades) and the ones that need
	 * the owning content's kind ("self" job sites are blocks; "self" kills are creatures). Run when the spec is attached
	 * to generated content, after every builder call.
	 */
	public void validateFor(DynamicContentType type, boolean block) {
		Set<String> advancementIds = new HashSet<>();
		for (DynamicAdvancement advancement : advancements) {
			if (!advancementIds.add(advancement.id())) ValidationProblems.report("Duplicate advancement id '" + advancement.id() + "'");
		}
		for (DynamicAdvancement advancement : advancements) {
			String parent = advancement.parent();
			if (ProgressionText.ID.matcher(parent).matches() && !advancementIds.contains(parent)) {
				ValidationProblems.report("Advancement '" + advancement.id() + "' parent '" + parent + "' is not an advancement of this spec");
			}
		}
		requireAcyclic(advancements);
		Set<String> questIds = new HashSet<>();
		for (DynamicQuest quest : quests) {
			if (!questIds.add(quest.id())) ValidationProblems.report("Duplicate quest id '" + quest.id() + "'");
		}
		for (DynamicQuest quest : quests) {
			for (String required : quest.requires()) {
				if (!required.startsWith("content:") && !questIds.contains(required)) {
					ValidationProblems.report("Quest '" + quest.id() + "' requires unknown quest '" + required + "'");
				}
			}
			if (!quest.advancement().isEmpty() && !advancementIds.contains(quest.advancement())) {
				ValidationProblems.report("Quest '" + quest.id() + "' awards unknown advancement '" + quest.advancement() + "'");
			}
		}
		requireAcyclicQuests(quests);
		for (DynamicQuest quest : quests) {
			if (quest.objectives().isEmpty()) ValidationProblems.report("Quest '" + quest.id() + "' needs at least one objective");
		}
		boolean selfTrades = trades.stream().anyMatch(trade -> trade.profession().equals("self"));
		if (selfTrades && profession == null) {
			ValidationProblems.report("Trades for profession \"self\" need .profession(DynamicProfession.of(...))");
		}
		if (profession != null && !selfTrades) {
			ValidationProblems.report("An invented profession needs at least one trade with profession \"self\"");
		}
		if (profession != null && selfTrades && trades.stream().noneMatch(trade -> trade.profession().equals("self") && trade.level() == 1)) {
			ValidationProblems.report("An invented profession needs a level-1 \"self\" trade (new villagers start at level 1)");
		}
		if (profession != null && profession.workstation().equals("self") && !block) {
			ValidationProblems.report("A profession's workstation \"self\" must be a generated block; use content:<block>");
		}
		List<DynamicObjective> objectives = new ArrayList<>();
		for (DynamicAdvancement advancement : advancements) if (advancement.trigger() != null) objectives.add(advancement.trigger());
		for (DynamicQuest quest : quests) objectives.addAll(quest.objectives());
		for (DynamicObjective objective : objectives) {
			if (objective.kind() == DynamicObjectiveKind.KILL && objective.target().equals("self") && type != DynamicContentType.ENTITY) {
				ValidationProblems.report("kill(\"self\") needs this content to be a creature");
			}
			if (objective.kind() == DynamicObjectiveKind.PLACE && objective.target().equals("self") && !block) {
				ValidationProblems.report("place(\"self\") needs this content to be a block");
			}
		}
	}

	private static void requireAcyclic(List<DynamicAdvancement> advancements) {
		Map<String, String> parents = new HashMap<>();
		for (DynamicAdvancement advancement : advancements) parents.put(advancement.id(), advancement.parent());
		for (String start : parents.keySet()) {
			Set<String> seen = new HashSet<>();
			for (String current = start; current != null && parents.containsKey(current); current = parents.get(current)) {
				if (!seen.add(current)) {
					ValidationProblems.report("Advancement parents form a loop at '" + start + "'");
					return;
				}
			}
		}
	}

	private static void requireAcyclicQuests(List<DynamicQuest> quests) {
		Map<String, List<String>> edges = new HashMap<>();
		for (DynamicQuest quest : quests) edges.put(quest.id(), quest.requires());
		Set<String> done = new HashSet<>();
		for (String start : edges.keySet()) {
			if (cycle(start, edges, new HashSet<>(), done)) {
				ValidationProblems.report("Quest requirements form a loop at '" + start + "'");
				return;
			}
		}
	}

	private static boolean cycle(String node, Map<String, List<String>> edges, Set<String> path, Set<String> done) {
		if (done.contains(node) || !edges.containsKey(node)) return false;
		if (!path.add(node)) return true;
		for (String next : edges.get(node)) if (cycle(next, edges, path, done)) return true;
		path.remove(node);
		done.add(node);
		return false;
	}
}
