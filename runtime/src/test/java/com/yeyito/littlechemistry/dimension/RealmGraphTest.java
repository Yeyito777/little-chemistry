package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Realm rules, arrivals, exits, conditions, and links: validation, JSON, and resolution. */
class RealmGraphTest {
	@BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	private static DynamicRealmRules everyRule() {
		return DynamicRealmRules.VANILLA.onlyBreak("minecraft:stone", "#logs", "content:glow_ore", "generated")
				.onlyPlace("minecraft:torch").withGamemode("adventure", true)
				.respawnAt("minecraft:overworld", DynamicRealmArrival.fixed(10, 70, -5)).withWeather("thunder")
				.withSetSpawn(false).withFallDamage(0.5F).withHunger(false).keepInventory(true).mobGriefing(false)
				.pvp(false).naturalRegen(false);
	}

	private static RealmLink everyLink() {
		return RealmLink.of("gate", "self", RealmExit.enter(5, 64, 5, 3, 66, 7).after(20), "minecraft:overworld",
						DynamicRealmArrival.random(100, -50, 32).facing(90).withEffect("shimmer").withSound("minecraft:block.portal.travel"))
				.when(RealmCondition.ALWAYS.whileSneaking(true).holding("minecraft:ender_pearl", true).withTag("pilgrim")
						.withChance(0.5F).withCooldown(100).forEntities(true).withCheck("quest_done"))
				.twoWay(RealmExit.below(-60), DynamicRealmArrival.point("altar"));
	}

	@Test
	void vanillaRulesAreVanilla() {
		assertTrue(DynamicRealmRules.VANILLA.isVanilla());
		assertFalse(DynamicRealmRules.VANILLA.withHunger(false).isVanilla());
		assertEquals(DynamicRealmRules.VANILLA, RealmJson.decodeRules(RealmJson.encodeRules(DynamicRealmRules.VANILLA)));
	}

	@Test
	void rulesRoundTripAndNormalize() {
		DynamicRealmRules rules = everyRule();
		assertEquals(rules, RealmJson.decodeRules(RealmJson.encodeRules(rules)));
		assertEquals(List.of("minecraft:stone", "#minecraft:logs", "content:glow_ore", "generated"), rules.breakable());
		assertEquals("true", rules.gameRules().get("minecraft:keep_inventory"));
		assertEquals("point", rules.respawn());
		assertNull(DynamicRealmRules.VANILLA.withGamemode("survival", false).respawn());
	}

	@Test
	void badRulesReportEveryProblem() {
		var outcome = ValidationProblems.collect(() -> new DynamicRealmRules(null, List.of(), null, List.of(), "hardcore", false,
				"point", null, null, "snow", null, 20F, null, java.util.Map.of("keep_inventory", " ")));
		String problems = String.join("\n", outcome.problems());
		assertTrue(problems.contains("gamemode"), problems);
		assertTrue(problems.contains("respawn point needs a dimension"), problems);
		assertTrue(problems.contains("weather"), problems);
		assertTrue(problems.contains("fallDamage"), problems);
		assertTrue(problems.contains("Game rule"), problems);
	}

	@Test
	void arrivalsRoundTrip() {
		for (DynamicRealmArrival arrival : List.of(DynamicRealmArrival.safe(), DynamicRealmArrival.safe(30, -40).withRadius(8),
				DynamicRealmArrival.point("spire"), DynamicRealmArrival.fixed(1.5, 80, -2.5).facing(180),
				DynamicRealmArrival.relative(8).offset(0, 0, 100), DynamicRealmArrival.random(0, 0, 500),
				DynamicRealmArrival.returnPoint().withEffect("fade"), DynamicRealmArrival.spawn().withSound("minecraft:entity.enderman.teleport"))) {
			assertEquals(arrival, RealmJson.decodeArrival(RealmJson.encodeArrival(arrival)), arrival.toString());
		}
	}

	@Test
	void linksRoundTrip() {
		RealmLink link = everyLink();
		assertEquals(link, RealmJson.decodeLink(RealmJson.encodeLink(link)));
		RealmLink portal = RealmLink.of("arch", "minecraft:overworld",
				RealmExit.portal(DynamicRealmPortal.of("minecraft:obsidian", "minecraft:flint_and_steel")), "glass_sea",
				DynamicRealmArrival.safe()).twoWay(null, null);
		assertEquals(portal, RealmJson.decodeLink(RealmJson.encodeLink(portal)));
		assertEquals("little_chemistry:glass_sea", portal.to());
		for (RealmExit exit : List.of(RealmExit.touch(0, 0, 0, 0, 10, 10), RealmExit.use(1, 2, 3, 1, 2, 3), RealmExit.above(300),
				RealmExit.timer(1200), RealmExit.api())) {
			assertEquals(exit, RealmJson.decodeExit(RealmJson.encodeExit(exit)));
		}
	}

	@Test
	void exitBoxesNormalize() {
		RealmExit exit = RealmExit.enter(5, 66, 7, 3, 64, 5);
		assertEquals(3, exit.x1());
		assertEquals(5, exit.x2());
		assertEquals(64, exit.y1());
		assertThrows(IllegalArgumentException.class, () -> RealmExit.enter(0, 0, 0, 1000, 1000, 1000));
		assertThrows(IllegalArgumentException.class, () -> RealmExit.timer(0));
	}

	@Test
	void linkValidation() {
		assertThrows(IllegalArgumentException.class, () -> RealmLink.of("Bad Id", "self", RealmExit.api(), "minecraft:overworld", null));
		assertThrows(IllegalArgumentException.class, () -> RealmLink.of("x", "self", RealmExit.api(), "minecraft:overworld", null)
				.twoWay(RealmExit.portal(DynamicRealmPortal.of("minecraft:obsidian", "minecraft:flint_and_steel")), null));
		assertThrows(IllegalArgumentException.class, () -> RealmCondition.ALWAYS.withChance(2F));
		assertThrows(IllegalArgumentException.class, () -> DynamicDimensionSpec.realm(DynamicRealmTerrain.normal())
				.withBiome(DynamicRealmBiome.of("a"))
				.withLink(RealmLink.of("elsewhere", "minecraft:overworld", RealmExit.api(), "minecraft:the_nether", null)));
	}

	@Test
	void selfResolvesAgainstTheDeclaringRealm() {
		RealmLink link = RealmLink.of("out", "self", RealmExit.portal(DynamicRealmPortal.of("self", "self")), "minecraft:overworld",
				DynamicRealmArrival.returnPoint()).when(RealmCondition.ALWAYS.holding("self", false));
		RealmLink resolved = link.resolve("little_chemistry:crystal_halls", "crystal_halls");
		assertEquals("crystal_halls/out", resolved.id());
		assertEquals("little_chemistry:crystal_halls", resolved.from());
		assertEquals("content:crystal_halls", resolved.exit().portal().frame());
		assertEquals("content:crystal_halls", resolved.exit().portal().activation());
		assertEquals("content:crystal_halls", resolved.condition().item());
	}

	@Test
	void commandPresetsAreValidRealms() {
		for (String style : List.of("normal", "amplified", "floating_islands", "caves", "caverns", "ocean", "void_islands",
				"void", "flat")) {
			DynamicDimensionSpec spec = RealmGraphCommands.preset(style, -1F, -1);
			assertEquals(1, spec.biomes().size(), style);
			assertFalse(RealmGraphCommands.preset(style, 0.3F, 6000).openSky(), style);
		}
	}

	@Test
	void specCarriesRulesArrivalAndLinks() {
		DynamicDimensionSpec spec = DynamicDimensionSpec.realm(DynamicRealmTerrain.floatingIslands())
				.withBiome(DynamicRealmBiome.of("sky")).withRules(everyRule()).withArrival(DynamicRealmArrival.point("dock"))
				.withLink(everyLink()).withSlot(512);
		assertEquals(spec, RealmJson.decode(RealmJson.encode(spec)));
		// Rules, arrival, and links change live; only setSpawn (bed and anchor rules) is part of the level's shape.
		DynamicDimensionSpec plain = DynamicDimensionSpec.realm(DynamicRealmTerrain.floatingIslands())
				.withBiome(DynamicRealmBiome.of("sky")).withSlot(512);
		assertFalse(spec.levelShape().equals(plain.levelShape()));
		assertEquals(spec.withRules(DynamicRealmRules.VANILLA.withSetSpawn(false)).levelShape(), spec.levelShape());
		assertEquals(plain.withRules(DynamicRealmRules.VANILLA.withSetSpawn(false)).levelShape(), spec.levelShape());
		assertThrows(IllegalArgumentException.class, () -> plain.withArrival(DynamicRealmArrival.returnPoint()));
	}
}
