package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.modifier.RuleVocabulary;

/**
 * {@code reference/contracts/modifiers.md}: named modifiers ("Vampiric", "Sharp") that any content may define, and
 * the rule vocabulary (stats, triggers, conditions, actions) modifiers and invented effects share.
 */
final class ModifiersContract {
	static final String PATH = "reference/contracts/modifiers.md";
	private static volatile String digest;

	private static final String TEXT = """
			# Modifiers and rules (optional, any result)

			A modifier is a named twist on a mob, player, or item: its name goes before the bearer's ("Vampiric Zombie",
			"Sharp Iron Sword"), in its colour, and it adds stats and short rules ("on hit: heal 30% of the damage"). One
			modifier multiplies every mob or item it fits into something new. `existing/MODIFIERS.md` lists every modifier
			in this world with what it does: use one of those by id when it fits; define a new one only for a twist none of
			them has. Any result may define up to 4 (`builder.modifier(...)`): a rune or essence that imbues it, a weapon
			that curses what it hits, a potion of a spell, a mob that spreads it, a workstation that applies it.

			```java
			builder.modifier(DynamicModifierSpec.of("vampiric", "Vampiric", ModifierPolarity.BUFF, 0x8A0F2A,
			            ModifierTarget.MOB, ModifierTarget.MELEE)
			        .withStat(ModifierStat.attribute("max_health", 0.2, "add_multiplied_base"))
			        .withRule(ModifierRule.on(ModifierTrigger.HIT)
			                .then("heal", "amount", "0.3", "of", "damage"))
			        .withRule(ModifierRule.on(ModifierTrigger.HURT).when("damage", "is", "#minecraft:is_fire")
			                .then("ignite", "on", "self", "seconds", "3"))
			        .withDescription("Heals 30% of the damage it deals"));
			```

			- `id` `[a-z][a-z0-9_]{0,47}`, unique in the world; `name` is the prefix (one or two words, up to 24 chars).
			- Polarity is for whatever carries it: `BUFF` helps the bearer (a Vampiric mob is a buff for the mob),
			  `CURSE` hurts it (Fragile, Glassy, Cursed), `QUIRK` is neither or both (Floaty, Pink). Prefer trade-offs
			  (Glassy: double damage, a tenth of the health) over pure gains or losses. Colour: the outline and name colour.
			- Targets: `MOB`, `PLAYER` (entities), `MELEE`, `RANGED`, `ARMOR`, `TOOL`, `CONSUMABLE`, `ITEM` (any stack). An
			  item modifier acts on its holder while the stack is in scope: weapons and tools in the main hand, armor worn,
			  others in either hand; `withScope(ItemScope.CARRIED)` anywhere in the inventory (charms, Volatile).
			- `withStacks(n)` lets it stack (stats compound per stack, damage/heal amounts multiply); `withGroup("edge")`
			  makes modifiers of one group exclusive (a new one replaces the old: Sharp/Dull). `withWeight(w)`: how often a
			  host's natural rolls pick it (default 10; 0 never rolls by itself, only when applied). `withRarity(-2..3)`
			  shifts an item's rarity tier. `withLifetime(seconds)`: it wears off on its own, then its `EXPIRED` rules run.
			  `withTags("magic", ...)`: words hosts select by. `withDescription("...")`: one tooltip line; without it the
			  tooltip shows the rules' plain summary (preview prints it: check it reads right).
			- Stats (passive while carried; `.when(...)` makes one conditional, e.g. Lunar
			  `ModifierStat.damageDealt(2.0).when("time", "is", "night")`): `attribute(id, amount, operation)` (any attribute:
			  `movement_speed`, `max_health`, `scale`, `gravity`, `attack_damage`, `follow_range`, `armor`,
			  `knockback_resistance`, `jump_strength`, `step_height`...), `damageDealt([typeOrTag,] multiplier)`,
			  `damageTaken([typeOrTag,] multiplier)` (`damageTaken("#minecraft:is_fire", 2)` is a fire weakness, 0 immunity),
			  `drops(multiplier)`, `xp(multiplier)`.
			- Rules: `ModifierRule.on(trigger)` or `ModifierRule.every(ticks)` (20 = 1 s), `.when(type, name, value, ...)`
			  conditions (all must hold), `.then(action...)`. Triggers: `APPLIED` (put on, or the stack entered scope),
			  `TICK`, `HIT` (bearer damaged something; other = victim), `HURT` (bearer took damage; other = attacker), `KILL`,
			  `DEATH` (other = killer), `USE` (item right-clicked), `EXPIRED`, `REMOVED`. Each rule's argument names and
			  ranges are below; `verify` rejects unknown types, arguments, ranges, and ids.

			Invented effects take the same vocabulary: `DynamicEffectSpec.withStat(...)` / `withRule(...)` (stacks =
			amplifier + 1), so an effect can do more than attributes and pulses ("Leaking: leaves an oil trail that hurts").

			Applying from code (any callback, live feature, ability, spell): `Modifiers.apply(livingEntity, "vampiric")`,
			`Modifiers.apply(entity, id, stacks, ticks)` (ticks 0 = its lifetime or permanent, -1 permanent),
			`Modifiers.apply(stack, id)`, `Modifiers.remove(entity|stack, id)`, `Modifiers.clear(entity|stack, polarity
			or null)`, `Modifiers.has/stacks/list(...)`, `Modifiers.roll(random, entity|stack, filter)`. Ids are any in
			`existing/MODIFIERS.md` or your own. Rules come first: write a rule whenever the vocabulary can say it. For the
			rest, an action `behavior` with a `key` calls `ModifierBehavior.modifierAction(ModifierContext, key)` on your
			`GeneratedBehaviorImpl` (bearer, other, damage, stacks, trigger, the item stack).

			`preview` writes `modifiers.png` (each modifier's prefixed mob and item name in its colour, outline swatch,
			polarity, and its plain rule summary) and `modifiers.md` (the same summary as text, also for effect rules).
			`verify` checks ids, targets, arguments, every referenced effect/modifier/entity/item/block/particle/sound/
			attribute, and that `behavior` actions have a `ModifierBehavior` to call.
			""";

	private ModifiersContract() {
	}

	static GenerationContracts.Contract document() {
		String api = digest;
		if (api == null) {
			api = ApiDigest.digest("Modifier API signatures", java.util.List.of(
					"com.yeyito.littlechemistry.modifier.Modifiers",
					"com.yeyito.littlechemistry.modifier.DynamicModifierSpec",
					"com.yeyito.littlechemistry.modifier.ModifierStat", "com.yeyito.littlechemistry.modifier.ModifierRule",
					"com.yeyito.littlechemistry.modifier.RuleAction", "com.yeyito.littlechemistry.modifier.RuleCondition",
					"com.yeyito.littlechemistry.modifier.ModifierContext",
					"com.yeyito.littlechemistry.behavior.ModifierBehavior"));
			digest = api;
		}
		return new GenerationContracts.Contract(PATH, TEXT + "\n## Rule vocabulary\n\n" + RuleVocabulary.reference()
				+ "\n" + api + "\n");
	}
}
