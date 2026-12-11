package com.yeyito.littlechemistry.modifier;

import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicAlchemy;
import com.yeyito.littlechemistry.content.DynamicAlchemyJson;
import com.yeyito.littlechemistry.content.DynamicAlchemyTest;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ModifierSpecTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	static DynamicModifierSpec vampiric() {
		return DynamicModifierSpec.of("vampiric", "Vampiric", ModifierPolarity.BUFF, 0xA01020, ModifierTarget.MOB,
						ModifierTarget.PLAYER, ModifierTarget.MELEE)
				.withRule(ModifierRule.on(ModifierTrigger.HIT).when("chance", "p", "0.5")
						.then("heal", "amount", "0.25", "of", "damage"))
				.withStat(ModifierStat.attribute("minecraft:max_health", -4, "add_value"))
				.withStacks(3).withGroup("blood").withWeight(20).withRarity(1);
	}

	static DynamicModifierSpec frostbound() {
		return DynamicModifierSpec.of("frostbound", "Frostbound", ModifierPolarity.QUIRK, 0x88CCFF, ModifierTarget.MOB)
				.withRule(ModifierRule.every(20).when("time", "is", "night")
						.then(RuleAction.of("trail_block", "block", "minecraft:snow", "seconds", "5"),
								RuleAction.of("particles", "particle", "snowflake")))
				.withStat(ModifierStat.damageTaken("#minecraft:is_fire", 2).when("weather", "is", "clear"))
				.withLifetime(30).withTags("cold");
	}

	@Test
	void vocabularyRejectsUnknownTypesArgsAndRanges() {
		assertThrows(IllegalArgumentException.class, () -> RuleAction.of("summon_meteor"));
		assertThrows(IllegalArgumentException.class, () -> RuleAction.of("heal", "amount", "2", "colour", "red"));
		assertThrows(IllegalArgumentException.class, () -> RuleAction.of("heal", "amount", "5000"));
		assertThrows(IllegalArgumentException.class, () -> RuleAction.of("heal"), "amount is required");
		assertThrows(IllegalArgumentException.class, () -> RuleCondition.of("time", "is", "dusk"));
		assertThrows(IllegalArgumentException.class, () -> RuleCondition.of("chance", "p", "lots"));
		RuleAction effect = RuleAction.of("effect", "id", "minecraft:slowness");
		assertEquals(5, effect.read().number("seconds"), "defaults fill in");
		assertEquals("other", RuleAction.of("damage", "amount", "2").read().text("on"));
	}

	@Test
	void ruleAndSpecLimits() {
		assertThrows(IllegalArgumentException.class, () -> ModifierRule.every(0).then("heal", "amount", "1"));
		assertThrows(IllegalArgumentException.class, () -> ModifierRule.every(72001).then("heal", "amount", "1"));
		RuleAction[] seven = new RuleAction[7];
		java.util.Arrays.fill(seven, RuleAction.of("heal", "amount", "1"));
		assertThrows(IllegalArgumentException.class, () -> ModifierRule.on(ModifierTrigger.HIT).then(seven));
		assertThrows(IllegalArgumentException.class, () -> DynamicModifierSpec.of("Bad Id", "X", ModifierPolarity.BUFF,
				0, ModifierTarget.MOB));
		assertThrows(IllegalArgumentException.class, () -> DynamicModifierSpec.of("long", "A".repeat(25),
				ModifierPolarity.BUFF, 0, ModifierTarget.MOB));
		assertThrows(IllegalArgumentException.class, () -> DynamicModifierSpec.of("none", "None",
				ModifierPolarity.BUFF, 0));
		assertThrows(IllegalArgumentException.class, () -> DynamicModifierSpec.of("brittle", "Brittle",
				ModifierPolarity.CURSE, 0, ModifierTarget.MOB).withRule(ModifierRule.on(ModifierTrigger.HURT)
				.then("break_item")), "item-only action on a mob-only modifier");
		assertThrows(IllegalArgumentException.class, () -> DynamicModifierSpec.of("idle", "Idle",
				ModifierPolarity.QUIRK, 0, ModifierTarget.MOB).requireUseful());
		DynamicModifierSpec.of("pink", "Pink", ModifierPolarity.QUIRK, 0xFF88CC, ModifierTarget.MOB)
				.withTags("cosmetic").requireUseful();
	}

	@Test
	void summariesReadAsPlainEnglish() {
		List<String> lines = vampiric().lines();
		String joined = String.join(" | ", lines);
		assertTrue(joined.contains("max health"), joined);
		assertTrue(joined.toLowerCase().contains("50%"), joined);
		assertTrue(joined.toLowerCase().contains("heal"), joined);
		String frost = String.join(" | ", frostbound().rules().summary());
		assertTrue(frost.contains("night"), frost);
		assertTrue(frost.contains("snow"), frost);
		assertTrue(frost.contains("fire"), frost);
		DynamicModifierSpec described = vampiric().withDescription("Heals from the blood it spills");
		assertEquals(List.of("Heals from the blood it spills"), described.lines());
	}

	@Test
	void lootMultipliersAreDetected() {
		assertFalse(vampiric().multipliesLoot());
		assertTrue(DynamicModifierSpec.of("wealthy", "Wealthy", ModifierPolarity.BUFF, 0xFFD700, ModifierTarget.MOB)
				.withStat(ModifierStat.drops(2)).multipliesLoot());
		assertTrue(DynamicModifierSpec.of("double", "Double", ModifierPolarity.CURSE, 0, ModifierTarget.MOB)
				.withRule(ModifierRule.on(ModifierTrigger.APPLIED).then("copy")).multipliesLoot());
	}

	@Test
	void jsonRoundTrips() {
		for (DynamicModifierSpec spec : List.of(vampiric(), frostbound())) {
			DynamicModifierSpec decoded = ModifierJson.decode(JsonParser.parseString(ModifierJson.encode(spec).toString())
					.getAsJsonObject());
			assertEquals(spec, decoded);
		}
		List<DynamicModifierSpec> all = ModifierJson.decodeAll("[" + ModifierJson.encode(vampiric()) + ","
				+ ModifierJson.encode(frostbound()) + "]");
		assertEquals(List.of(vampiric(), frostbound()), all);
	}

	@Test
	void alchemyCarriesModifiersAndEffectRules() {
		DynamicEffectSpec effect = DynamicAlchemyTest.quicksilver()
				.withRule(ModifierRule.on(ModifierTrigger.HURT).then("effect", "id", "minecraft:slowness", "on", "other"));
		DynamicAlchemy alchemy = new DynamicAlchemy(List.of(effect), List.of()).withModifier(vampiric())
				.withModifier(frostbound());
		DynamicAlchemy decoded = DynamicAlchemyJson.decode(DynamicAlchemyJson.encode(alchemy));
		assertEquals(alchemy.modifiers(), decoded.modifiers());
		assertEquals(effect.rules(), decoded.effects().getFirst().rules());
		DynamicAlchemy legacy = DynamicAlchemyJson.decode(DynamicAlchemyJson.encode(
				new DynamicAlchemy(List.of(DynamicAlchemyTest.quicksilver()), List.of())));
		assertTrue(legacy.modifiers().isEmpty());
		assertTrue(legacy.effects().getFirst().rules().isEmpty());
		assertThrows(IllegalArgumentException.class, () -> alchemy.withModifier(vampiric()), "duplicate id");
		assertFalse(new DynamicAlchemy(List.of(), List.of()).withModifier(frostbound()).isEmpty());
	}

	@Test
	void dataStacksReplacesAndCaps() {
		ModifierData data = ModifierData.EMPTY.with("vampiric", 1, 0).with("frostbound", 2, 500);
		assertEquals(2, data.stacks("frostbound"));
		data = data.with("vampiric", 3, 0);
		assertEquals(3, data.stacks("vampiric"));
		assertEquals(2, data.list().size());
		assertEquals(0, data.with("vampiric", 0, 0).stacks("vampiric"), "zero stacks removes");
		ModifierData full = ModifierData.EMPTY;
		for (int index = 0; index < ModifierData.MAX_ENTRIES + 4; index++) full = full.with("m" + index, 1, 0);
		assertEquals(ModifierData.MAX_ENTRIES, full.list().size());
		assertTrue(data.without(entry -> true).isEmpty());
		assertTrue(data.get("frostbound") != null && !data.get("frostbound").permanent());
	}

	@Test
	void verificationNamesEveryProblem() {
		String plain = DynamicBehaviorSource.completeLegacySource(null);
		DynamicModifierSpec broken = DynamicModifierSpec.of("hexed", "Hexed", ModifierPolarity.CURSE, 0x550055,
						ModifierTarget.MOB)
				.withStat(ModifierStat.attribute("minecraft:luckiness", 1, "add_value"))
				.withRule(ModifierRule.on(ModifierTrigger.HIT).then(RuleAction.of("effect", "id", "minecraft:doom"),
						RuleAction.of("add_modifier", "id", "nonexistent"), RuleAction.of("spawn", "entity", "minecraft:dragonling"),
						RuleAction.of("behavior", "key", "hex")));
		List<String> problems = ModifierVerification.validate("hex_rune", new DynamicAlchemy(List.of(), List.of())
				.withModifier(broken), plain, List.of());
		String joined = String.join("\n", problems);
		assertTrue(joined.contains("luckiness"), joined);
		assertTrue(joined.contains("minecraft:doom"), joined);
		assertTrue(joined.contains("nonexistent"), joined);
		assertTrue(joined.contains("dragonling"), joined);
		assertTrue(joined.contains("ModifierBehavior"), joined);
		List<String> fine = ModifierVerification.validate("vamp_rune", new DynamicAlchemy(List.of(), List.of())
				.withModifier(vampiric()).withModifier(frostbound()), plain, List.of());
		assertEquals(List.of(), fine);
		DynamicModifierSpec chained = DynamicModifierSpec.of("bleeding", "Bleeding", ModifierPolarity.CURSE, 0xAA0000,
				ModifierTarget.MOB).withRule(ModifierRule.on(ModifierTrigger.HIT).then("add_modifier", "id", "vampiric"));
		assertEquals(List.of(), ModifierVerification.validate("x", new DynamicAlchemy(List.of(), List.of())
				.withModifier(vampiric()).withModifier(chained), plain, List.of()), "own modifiers resolve");
	}

	@Test
	void referenceDocumentsEveryType() {
		String reference = RuleVocabulary.reference();
		for (RuleVocabulary.Type type : RuleVocabulary.actions()) assertTrue(reference.contains("`" + type.name() + "`"), type.name());
		for (RuleVocabulary.Type type : RuleVocabulary.conditions()) assertTrue(reference.contains("`" + type.name() + "`"), type.name());
	}

	@Test
	void tooltipSummariesWrapAtClausesAndWords() {
		List<String> lines = ModifierDisplay.wrap("+1 damage; heals 15% of damage dealt; kills heal 1 heart and grant Strength for 6 seconds", 26);
		assertEquals(List.of("+1 damage", "heals 15% of damage dealt", "kills heal 1 heart and", "grant Strength for 6", "seconds"), lines);
	}
}
