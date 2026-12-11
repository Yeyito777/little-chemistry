package com.yeyito.littlechemistry.gameplay.modifiers;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicAlchemy;
import com.yeyito.littlechemistry.modifier.DynamicModifierSpec;
import com.yeyito.littlechemistry.modifier.ModifierJson;
import com.yeyito.littlechemistry.modifier.ModifierPolarity;
import com.yeyito.littlechemistry.modifier.ModifierRegistry;
import com.yeyito.littlechemistry.modifier.ModifierTarget;
import com.yeyito.littlechemistry.modifier.ModifierVerification;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class StarterModifiersTest {
	private static List<DynamicModifierSpec> starter;
	private static ModifierRolls rolls;

	@BeforeAll
	static void load() throws Exception {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		starter = ModifierJson.decodeAll(resource("starter.json"));
		rolls = ModifierRolls.parse(resource("rolls.json"));
		ModifierRegistry.replaceHosted("little_chemistry", starter);
	}

	private static String resource(String name) throws Exception {
		try (InputStream in = StarterModifiersTest.class.getResourceAsStream("/data/little_chemistry/modifiers/" + name)) {
			assertNotNull(in, name);
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	@Test
	void everyStarterModifierIsValidAndReferencesRealThings() {
		assertTrue(starter.size() >= 24, "starter set size " + starter.size());
		String plain = DynamicBehaviorSource.completeLegacySource(null);
		List<String> problems = new ArrayList<>();
		for (int from = 0; from < starter.size(); from += 4) {
			DynamicAlchemy alchemy = new DynamicAlchemy(List.of(), List.of());
			for (DynamicModifierSpec spec : starter.subList(from, Math.min(starter.size(), from + 4))) {
				alchemy = alchemy.withModifier(spec);
			}
			problems.addAll(ModifierVerification.validate("starter", alchemy, plain, List.of()).stream()
					.filter(problem -> !problem.contains("hand-made modifiers")).toList());
		}
		assertEquals(List.of(), problems);
		for (DynamicModifierSpec spec : starter) {
			spec.requireUseful();
			assertFalse(spec.lines().isEmpty(), spec.id());
		}
	}

	@Test
	void eachRollPoolHasSomethingAndRespectsTheRules() {
		RandomSource random = RandomSource.create(7);
		// Passive animals: quirks that do not multiply loot.
		List<DynamicModifierSpec> passive = starter.stream().filter(spec -> spec.allows(ModifierTarget.MOB)
				&& spec.polarity() == ModifierPolarity.QUIRK && !spec.multipliesLoot() && spec.weight() > 0).toList();
		assertTrue(passive.size() >= 2, "passive pool " + passive);
		// Crafted gear: buffs and quirks for every item kind that matters.
		for (ModifierTarget kind : List.of(ModifierTarget.MELEE, ModifierTarget.RANGED, ModifierTarget.ARMOR, ModifierTarget.TOOL)) {
			DynamicModifierSpec picked = ModifierRolls.pick(random, starter,
					spec -> spec.allows(kind) && spec.polarity() != ModifierPolarity.CURSE, 1);
			assertNotNull(picked, "crafted " + kind);
		}
		// Curses on gear are trade-offs: each has something good too (a description says so or a stat helps).
		for (DynamicModifierSpec spec : starter) {
			if (spec.polarity() == ModifierPolarity.CURSE && spec.itemTarget()) {
				assertTrue(spec.rules().stats().size() >= 1, spec.id() + " has an upside");
			}
		}
		// Weighted picks follow weights and the curse factor.
		Map<String, Integer> counts = new HashMap<>();
		for (int index = 0; index < 20000; index++) {
			DynamicModifierSpec picked = ModifierRolls.pick(random, starter, spec -> spec.allows(ModifierTarget.MELEE), 0);
			counts.merge(picked.id(), 1, Integer::sum);
			assertTrue(picked.polarity() != ModifierPolarity.CURSE);
		}
		assertTrue(counts.get("sharp") > counts.getOrDefault("lunar", 0), counts.toString());
	}

	@Test
	void mobChancesFollowDifficultyPlaceAndReason() {
		ModifierRolls.Mobs mobs = rolls.mobs();
		double easy = mobs.chance(Difficulty.EASY, 0, false, "minecraft:overworld", 64, EntitySpawnReason.NATURAL);
		double hard = mobs.chance(Difficulty.HARD, 1, true, "minecraft:the_end", -20, EntitySpawnReason.NATURAL);
		assertEquals(0.04, easy, 1e-9);
		assertEquals(Math.min(mobs.max(), 0.14 + 0.10 + 0.05 + 0.08 + 0.04), hard, 1e-9);
		assertEquals(0, mobs.chance(Difficulty.PEACEFUL, 1, true, "minecraft:overworld", 0, EntitySpawnReason.NATURAL));
		assertEquals(0, mobs.chance(Difficulty.HARD, 1, true, "minecraft:overworld", 0, EntitySpawnReason.SPAWN_ITEM_USE));
		assertEquals(0, mobs.chance(Difficulty.HARD, 1, true, "minecraft:overworld", 0, EntitySpawnReason.BREEDING));
		assertEquals(0, mobs.chance(Difficulty.HARD, 1, true, "minecraft:overworld", 0, EntitySpawnReason.COMMAND));
		assertEquals(0, mobs.chance(Difficulty.HARD, 1, true, "minecraft:overworld", 0, EntitySpawnReason.MOB_SUMMONED));
		double natural = mobs.chance(Difficulty.NORMAL, 0, false, "minecraft:overworld", 64, EntitySpawnReason.NATURAL);
		assertEquals(natural / 2, mobs.chance(Difficulty.NORMAL, 0, false, "minecraft:overworld", 64,
				EntitySpawnReason.SPAWNER), 1e-9);
		assertEquals(natural + 0.10, mobs.chance(Difficulty.NORMAL, 0, false, "little_chemistry:realm_3", 64,
				EntitySpawnReason.NATURAL), 1e-9);
		for (String boss : List.of("minecraft:wither", "minecraft:ender_dragon", "minecraft:warden", "minecraft:elder_guardian")) {
			assertTrue(mobs.neverRoll().contains(boss), boss);
		}
		// Extra modifiers come rarer: over many rolls, two or more are about chance x factor as often.
		RandomSource random = RandomSource.create(3);
		int one = 0;
		int more = 0;
		for (int index = 0; index < 100000; index++) {
			int count = mobs.count(random, 0.5);
			if (count >= 1) one++;
			if (count >= 2) more++;
			assertTrue(count <= mobs.maxModifiers());
		}
		assertEquals(0.5 * mobs.extraRollFactor(), more / (double) one, 0.02);
	}

	@Test
	void essenceTooltipLinesFitTheTooltipWidth() {
		for (DynamicModifierSpec spec : starter) {
			List<String> lines = new ArrayList<>(ModifierEssenceItem.effects(spec));
			assertFalse(lines.isEmpty(), spec.id());
			lines.addAll(ModifierEssenceItem.suits(spec));
			for (String line : lines) {
				assertTrue(line.length() <= ModifierEssenceItem.LINE_LENGTH || !line.contains(" "), spec.id() + ": " + line);
			}
			assertEquals(spec.itemTargets().isEmpty(), ModifierEssenceItem.suits(spec).isEmpty(), spec.id());
		}
		assertTrue(starter.stream().anyMatch(spec -> ModifierEssenceItem.effects(spec).size() > spec.lines().size()),
				"some starter summary is long enough to wrap");
	}
}
