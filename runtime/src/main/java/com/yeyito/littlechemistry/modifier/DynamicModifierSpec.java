package com.yeyito.littlechemistry.modifier;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A named modifier ("Vampiric", "Sharp", "Leaking"): a prefix put before the name of the mob or item that carries it,
 * a polarity for its bearer, a colour (name prefix, outline, tooltip), and the {@link ModifierRules} it adds.
 *
 * @param id          world-unique id {@code [a-z][a-z0-9_]{0,47}}; also how code names it
 * @param name        the prefix ("Vampiric"), up to 24 characters
 * @param polarity    buff, quirk, or curse for whatever carries it
 * @param color       0xRRGGBB
 * @param description one short line for tooltips; empty to show the rules' own summary
 * @param targets     what it may go on (mob, player, and item kinds)
 * @param scope       item modifiers: where the stack must be to act (null: from the item's kind)
 * @param maxStacks   how many times it may stack on one bearer (1 = never)
 * @param group       exclusive group: one bearer carries at most one modifier of a group ("" = none)
 * @param weight      natural roll weight for hosts that roll modifiers (0 = never rolls by itself)
 * @param rarity      how much it raises (or lowers) an item's rarity tier, -2..3
 * @param lifetime    seconds it lasts when applied without an explicit duration (0 = until removed); it then expires
 * @param tags        free words hosts and code select by ("magic", "elemental"), up to 8
 * @param rules       stats and triggered rules
 */
public record DynamicModifierSpec(
		String id,
		String name,
		ModifierPolarity polarity,
		int color,
		String description,
		List<ModifierTarget> targets,
		ItemScope scope,
		int maxStacks,
		String group,
		int weight,
		int rarity,
		int lifetime,
		List<String> tags,
		ModifierRules rules
) {
	public static final int MAX_NAME_CHARS = 24;
	public static final int MAX_DESCRIPTION_CHARS = 120;
	public static final int MAX_STACKS = 16;
	public static final int MAX_TAGS = 8;
	static final Pattern ID = Pattern.compile("[a-z][a-z0-9_]{0,47}");
	private static final Pattern TAG = Pattern.compile("[a-z][a-z0-9_]{0,23}");

	public DynamicModifierSpec {
		if (id == null || !ID.matcher(id).matches()) {
			throw new IllegalArgumentException("Modifier id must match [a-z][a-z0-9_]{0,47}: " + id);
		}
		if (name == null || name.isBlank()) throw new IllegalArgumentException("Modifier '" + id + "' needs a name");
		name = name.strip();
		if (name.length() > MAX_NAME_CHARS) {
			throw new IllegalArgumentException("Modifier name is longer than " + MAX_NAME_CHARS + " characters: " + name);
		}
		for (int index = 0; index < name.length(); index++) {
			if (Character.isISOControl(name.charAt(index)) || name.charAt(index) == '§') {
				throw new IllegalArgumentException("Modifier name has control or formatting characters");
			}
		}
		if (polarity == null) throw new IllegalArgumentException("Modifier '" + id + "' needs a polarity");
		if (color < 0 || color > 0xFFFFFF) throw new IllegalArgumentException("Modifier colour must be 0xRRGGBB");
		description = description == null ? "" : description.strip();
		if (description.length() > MAX_DESCRIPTION_CHARS) {
			throw new IllegalArgumentException("Modifier description is longer than " + MAX_DESCRIPTION_CHARS);
		}
		targets = targets == null ? List.of() : List.copyOf(new LinkedHashSet<>(targets));
		if (targets.isEmpty()) throw new IllegalArgumentException("Modifier '" + id + "' needs at least one target");
		if (maxStacks < 1 || maxStacks > MAX_STACKS) throw new IllegalArgumentException("maxStacks must be 1-" + MAX_STACKS);
		group = group == null ? "" : group.strip();
		if (!group.isEmpty() && !TAG.matcher(group).matches()) {
			throw new IllegalArgumentException("Modifier group must match [a-z][a-z0-9_]{0,23}: " + group);
		}
		if (weight < 0 || weight > 1000) throw new IllegalArgumentException("Modifier weight must be 0-1000");
		if (rarity < -2 || rarity > 3) throw new IllegalArgumentException("Modifier rarity shift must be -2..3");
		if (lifetime < 0 || lifetime > 31_536_000) throw new IllegalArgumentException("Modifier lifetime must be 0 (permanent) or seconds");
		tags = tags == null ? List.of() : List.copyOf(new LinkedHashSet<>(tags));
		if (tags.size() > MAX_TAGS) throw new IllegalArgumentException("A modifier has at most " + MAX_TAGS + " tags");
		for (String tag : tags) {
			if (tag == null || !TAG.matcher(tag).matches()) throw new IllegalArgumentException("Bad modifier tag: " + tag);
		}
		if (rules == null) rules = ModifierRules.NONE;
		boolean entity = false;
		boolean item = false;
		for (ModifierTarget target : targets) {
			if (target.item()) item = true;
			else entity = true;
		}
		for (ModifierRule rule : rules.rules()) {
			if (rule.trigger() == ModifierTrigger.USE && !item) {
				throw new IllegalArgumentException("Modifier '" + id + "' has a 'use' rule but no item target");
			}
			for (RuleAction action : rule.then()) {
				if ((action.type().equals("break_item") || action.type().equals("use_item")) && !item) {
					throw new IllegalArgumentException("Modifier '" + id + "' uses '" + action.type()
							+ "' but no item target");
				}
				if (action.type().equals("copy") && !entity) {
					throw new IllegalArgumentException("Modifier '" + id + "' uses 'copy' but no mob target");
				}
			}
		}
	}

	/** A modifier with defaults (stacks 1, weight 10, scope from the item); add stats and rules with {@code with...}. */
	public static DynamicModifierSpec of(String id, String name, ModifierPolarity polarity, int color,
			ModifierTarget... targets) {
		return new DynamicModifierSpec(id, name, polarity, color, "", List.of(targets), null, 1, "", 10, 0, 0, List.of(),
				ModifierRules.NONE);
	}

	/** Refuses a modifier that does nothing (unless tagged {@code cosmetic}, like a harmless Pink). */
	public void requireUseful() {
		if (rules.isEmpty() && !tags.contains("cosmetic")) {
			throw new IllegalArgumentException("Modifier '" + id + "' does nothing: give it stats or rules (or the tag "
					+ "'cosmetic' for a deliberately harmless one)");
		}
	}

	public DynamicModifierSpec withStat(ModifierStat stat) {
		return withRules(rules.withStat(stat));
	}

	public DynamicModifierSpec withRule(ModifierRule rule) {
		return withRules(rules.withRule(rule));
	}

	public DynamicModifierSpec withRules(ModifierRules value) {
		return new DynamicModifierSpec(id, name, polarity, color, description, targets, scope, maxStacks, group, weight,
				rarity, lifetime, tags, value);
	}

	public DynamicModifierSpec withDescription(String value) {
		return new DynamicModifierSpec(id, name, polarity, color, value, targets, scope, maxStacks, group, weight,
				rarity, lifetime, tags, rules);
	}

	public DynamicModifierSpec withScope(ItemScope value) {
		return new DynamicModifierSpec(id, name, polarity, color, description, targets, value, maxStacks, group, weight,
				rarity, lifetime, tags, rules);
	}

	public DynamicModifierSpec withStacks(int value) {
		return new DynamicModifierSpec(id, name, polarity, color, description, targets, scope, value, group, weight,
				rarity, lifetime, tags, rules);
	}

	public DynamicModifierSpec withGroup(String value) {
		return new DynamicModifierSpec(id, name, polarity, color, description, targets, scope, maxStacks, value, weight,
				rarity, lifetime, tags, rules);
	}

	public DynamicModifierSpec withWeight(int value) {
		return new DynamicModifierSpec(id, name, polarity, color, description, targets, scope, maxStacks, group, value,
				rarity, lifetime, tags, rules);
	}

	/** Seconds it lasts when applied without a duration; when it runs out its {@code expired} rules run. */
	public DynamicModifierSpec withLifetime(int seconds) {
		return new DynamicModifierSpec(id, name, polarity, color, description, targets, scope, maxStacks, group, weight,
				rarity, seconds, tags, rules);
	}

	public DynamicModifierSpec withRarity(int value) {
		return new DynamicModifierSpec(id, name, polarity, color, description, targets, scope, maxStacks, group, weight,
				value, lifetime, tags, rules);
	}

	public DynamicModifierSpec withTags(String... values) {
		List<String> next = new ArrayList<>(tags);
		next.addAll(List.of(values));
		return new DynamicModifierSpec(id, name, polarity, color, description, targets, scope, maxStacks, group, weight,
				rarity, lifetime, next, rules);
	}

	public boolean allows(ModifierTarget target) {
		if (targets.contains(target)) return true;
		return target.item() && targets.contains(ModifierTarget.ITEM);
	}

	public boolean entityTarget() {
		return targets.contains(ModifierTarget.MOB) || targets.contains(ModifierTarget.PLAYER);
	}

	public boolean itemTarget() {
		for (ModifierTarget target : targets) if (target.item()) return true;
		return false;
	}

	public Set<ModifierTarget> itemTargets() {
		EnumSet<ModifierTarget> result = EnumSet.noneOf(ModifierTarget.class);
		for (ModifierTarget target : targets) if (target.item()) result.add(target);
		return result;
	}

	/**
	 * Whether it multiplies what its bearer is worth: more drops or experience, copies, spawned or dropped things.
	 * Hosts keep such modifiers off farmable animals.
	 */
	public boolean multipliesLoot() {
		for (ModifierStat stat : rules.stats()) {
			if ((stat.stat().equals("drops") || stat.stat().equals("xp")) && stat.amount() > 1) return true;
		}
		for (ModifierRule rule : rules.rules()) {
			for (RuleAction action : rule.then()) {
				if (action.type().equals("copy") || action.type().equals("drop") || action.type().equals("spawn")) return true;
			}
		}
		return false;
	}

	/** Tooltip/description lines: the authored description, or the rules' summary. */
	public List<String> lines() {
		if (!description.isEmpty()) return List.of(description);
		return rules.summary();
	}
}
