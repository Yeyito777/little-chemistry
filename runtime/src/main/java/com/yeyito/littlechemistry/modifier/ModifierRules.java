package com.yeyito.littlechemistry.modifier;

import java.util.ArrayList;
import java.util.List;

/** Passive stats plus triggered rules: what a modifier, or an invented effect, does. */
public record ModifierRules(List<ModifierStat> stats, List<ModifierRule> rules) {
	public static final int MAX_STATS = 8;
	public static final int MAX_RULES = 8;
	public static final ModifierRules NONE = new ModifierRules(List.of(), List.of());

	public ModifierRules {
		stats = stats == null ? List.of() : List.copyOf(stats);
		rules = rules == null ? List.of() : List.copyOf(rules);
		if (stats.size() > MAX_STATS) throw new IllegalArgumentException("At most " + MAX_STATS + " stats");
		if (rules.size() > MAX_RULES) throw new IllegalArgumentException("At most " + MAX_RULES + " rules");
	}

	public boolean isEmpty() {
		return stats.isEmpty() && rules.isEmpty();
	}

	public ModifierRules withStat(ModifierStat stat) {
		List<ModifierStat> next = new ArrayList<>(stats);
		next.add(stat);
		return new ModifierRules(next, rules);
	}

	public ModifierRules withRule(ModifierRule rule) {
		List<ModifierRule> next = new ArrayList<>(rules);
		next.add(rule);
		return new ModifierRules(stats, next);
	}

	public boolean has(ModifierTrigger trigger) {
		for (ModifierRule rule : rules) if (rule.trigger() == trigger) return true;
		return false;
	}

	public boolean hasConditionalAttributes() {
		for (ModifierStat stat : stats) if (stat.stat().equals("attribute") && stat.conditional()) return true;
		return false;
	}

	/** One plain line per stat and rule ("+25% damage dealt", "On hit: heals the bearer by 30% of the damage"). */
	public List<String> summary() {
		List<String> lines = new ArrayList<>();
		for (ModifierStat stat : stats) lines.add(capital(stat.summary()));
		for (ModifierRule rule : rules) lines.add(rule.summary());
		return lines;
	}

	static String capital(String text) {
		return text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
	}
}
