package com.yeyito.littlechemistry.modifier;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A passive stat change while the modifier (or effect) is carried, optionally only while {@code when} holds
 * (re-checked about once a second for attributes, at the moment of the hit for damage).
 *
 * <ul>
 *   <li>{@code attribute}: {@code key} is any attribute id ({@code movement_speed}, {@code max_health},
 *   {@code scale}, {@code gravity}, {@code attack_damage}, {@code follow_range}, ...); {@code amount} with
 *   {@code operation} add_value | add_multiplied_base | add_multiplied_total, times stacks.</li>
 *   <li>{@code damage_dealt} / {@code damage_taken}: damage multiplier ({@code amount} 1.25 = +25%, 0.5 = half, 0 =
 *   immune), per stack compounding; {@code key} empty for all damage or a damage type id / #tag
 *   ({@code #minecraft:is_fire}: a fire weakness).</li>
 *   <li>{@code drops} / {@code xp}: multiplier on the bearer's death loot / experience (0 = none, 2 = double).</li>
 * </ul>
 */
public record ModifierStat(String stat, String key, double amount, String operation, List<RuleCondition> when) {
	public static final List<String> STATS = List.of("attribute", "damage_dealt", "damage_taken", "drops", "xp");
	public static final List<String> OPERATIONS = List.of("add_value", "add_multiplied_base", "add_multiplied_total");
	private static final Pattern ID = Pattern.compile("#?([a-z0-9_.-]+:)?[a-z0-9_./-]+");

	public ModifierStat {
		if (stat == null || !STATS.contains(stat.strip())) {
			throw new IllegalArgumentException("Unknown stat '" + stat + "': use " + String.join(", ", STATS));
		}
		stat = stat.strip();
		key = key == null ? "" : key.strip();
		when = when == null ? List.of() : List.copyOf(when);
		if (when.size() > ModifierRule.MAX_CONDITIONS) throw new IllegalArgumentException("A stat has at most "
				+ ModifierRule.MAX_CONDITIONS + " conditions");
		if (!Double.isFinite(amount)) throw new IllegalArgumentException("Stat amount must be finite");
		switch (stat) {
			case "attribute" -> {
				if (key.isEmpty() || key.startsWith("#") || !ID.matcher(key).matches()) {
					throw new IllegalArgumentException("An attribute stat needs an attribute id: " + key);
				}
				if (!key.contains(":")) key = "minecraft:" + key;
				if (operation == null || operation.isBlank()) operation = "add_value";
				operation = operation.strip().toLowerCase(Locale.ROOT);
				if (!OPERATIONS.contains(operation)) {
					throw new IllegalArgumentException("Unknown attribute operation '" + operation + "': use "
							+ String.join(", ", OPERATIONS));
				}
				if (Math.abs(amount) > 1024) throw new IllegalArgumentException("Attribute stat amount must be within +-1024");
			}
			case "damage_dealt", "damage_taken" -> {
				if (!key.isEmpty() && !ID.matcher(key).matches()) {
					throw new IllegalArgumentException("A damage stat's key is empty, a damage type id, or #tag: " + key);
				}
				if (amount < 0 || amount > 10) throw new IllegalArgumentException("A damage multiplier must be 0-10");
				operation = "";
			}
			default -> {
				if (!key.isEmpty()) throw new IllegalArgumentException("A " + stat + " stat takes no key");
				if (amount < 0 || amount > 8) throw new IllegalArgumentException("A " + stat + " multiplier must be 0-8");
				operation = "";
			}
		}
	}

	public static ModifierStat attribute(String attribute, double amount, String operation) {
		return new ModifierStat("attribute", attribute, amount, operation, List.of());
	}

	public static ModifierStat damageDealt(double multiplier) {
		return new ModifierStat("damage_dealt", "", multiplier, "", List.of());
	}

	public static ModifierStat damageDealt(String typeOrTag, double multiplier) {
		return new ModifierStat("damage_dealt", typeOrTag, multiplier, "", List.of());
	}

	public static ModifierStat damageTaken(double multiplier) {
		return new ModifierStat("damage_taken", "", multiplier, "", List.of());
	}

	public static ModifierStat damageTaken(String typeOrTag, double multiplier) {
		return new ModifierStat("damage_taken", typeOrTag, multiplier, "", List.of());
	}

	public static ModifierStat drops(double multiplier) {
		return new ModifierStat("drops", "", multiplier, "", List.of());
	}

	public static ModifierStat xp(double multiplier) {
		return new ModifierStat("xp", "", multiplier, "", List.of());
	}

	/** This stat, only while the condition also holds. */
	public ModifierStat when(String type, String... pairs) {
		List<RuleCondition> next = new java.util.ArrayList<>(when);
		next.add(RuleCondition.of(type, pairs));
		return new ModifierStat(stat, key, amount, operation, next);
	}

	public boolean conditional() {
		return !when.isEmpty();
	}

	public String summary() {
		String text = switch (stat) {
			case "attribute" -> {
				String name = RuleVocabulary.bare(key);
				yield switch (operation) {
					case "add_value" -> (amount >= 0 ? "+" : "") + RuleVocabulary.fmt(amount) + " " + name;
					default -> (amount >= 0 ? "+" : "") + RuleVocabulary.pct(amount) + " " + name;
				};
			}
			case "damage_dealt" -> multiplier("damage dealt") + (key.isEmpty() ? "" : " (" + RuleVocabulary.bare(key) + ")");
			case "damage_taken" -> amount == 0 ? "immune to " + (key.isEmpty() ? "damage" : RuleVocabulary.bare(key))
					: multiplier("damage taken") + (key.isEmpty() ? "" : " from " + RuleVocabulary.bare(key));
			case "drops" -> amount == 0 ? "drops nothing" : multiplier("drops");
			default -> amount == 0 ? "no experience" : multiplier("experience");
		};
		StringBuilder full = new StringBuilder(text);
		for (RuleCondition condition : when) full.append(", ").append(condition.summary());
		return full.toString();
	}

	private String multiplier(String what) {
		if (amount == 2) return "double " + what;
		if (amount == 3) return "triple " + what;
		if (amount == 0.5) return "half " + what;
		double change = amount - 1;
		return (change >= 0 ? "+" : "") + RuleVocabulary.pct(change) + " " + what;
	}
}
