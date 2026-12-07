package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.ValidationProblems;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DynamicProgressionSpecTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	static DynamicProgressionSpec gemcutter() {
		return DynamicProgressionSpec.create()
				.profession(DynamicProfession.of("Gemcutter").withColors(0x2E4A7A, 0xD8C27A))
				.trade(DynamicTrade.buy("self", 1, "minecraft:amethyst_shard", 8, 1))
				.trade(DynamicTrade.sell("self", 2, "self", 1, 6).withMaxUses(8))
				.trade(DynamicTrade.of("minecraft:toolsmith", 3, "minecraft:diamond", 1, "self", 1).withSecondCost("minecraft:emerald", 10))
				.trade(DynamicTrade.sell(DynamicTrade.WANDERING_TRADER, 1, "self", 1, 5).withChance(0.5F))
				.loot(DynamicLoot.of("minecraft:chests/village/*", "self", 1, 2, 0.15F))
				.loot(DynamicLoot.weighted("minecraft:gameplay/fishing", "self", 1, 1, 2))
				.loot(DynamicLoot.of("minecraft:entities/zombie", "self", 1, 1, 0.05F).byPlayer().withLootingBonus(1))
				.advancement(DynamicAdvancement.of("first_cut", "First Cut", "Craft a Gem Cutting Table")
						.withParent("minecraft:story/mine_diamond").withFrame(DynamicAdvancementFrame.GOAL)
						.when(DynamicObjective.craft("self", 1)).withXp(50))
				.advancement(DynamicAdvancement.of("master", "Master Cutter", "Finish the gemcutter's work")
						.withParent("first_cut").withFrame(DynamicAdvancementFrame.CHALLENGE).withReward("minecraft:emerald", 5))
				.quest(DynamicQuest.of("apprentice", "The Apprentice", "Bring four amethyst shards.")
						.startsWhen(DynamicQuestStart.CODE).objective(DynamicObjective.obtain("minecraft:amethyst_shard", 4))
						.consumesItems().withReward("minecraft:emerald", 3))
				.quest(DynamicQuest.of("journeyman", "Journeyman", "Cut a garnet and see a village.").requires("apprentice")
						.objective(DynamicObjective.place("self", 1))
						.objective(DynamicObjective.visitStructure("minecraft:village_plains"))
						.objective(DynamicObjective.kill("#minecraft:undead", 5))
						.withXp(30).withAdvancement("master"));
	}

	@Test
	void fullSpecValidatesAndRoundTripsThroughCatalogJson() {
		DynamicProgressionSpec spec = gemcutter();
		spec.validateFor(DynamicContentType.BLOCK, true);
		DynamicProgressionSpec decoded = ProgressionJson.decode(ProgressionJson.encode(spec));
		assertEquals(spec, decoded);
		assertEquals(ProgressionIndex.tradeKey("x", 0, spec.trades().get(0)), ProgressionIndex.tradeKey("x", 0, decoded.trades().get(0)));
		assertNull(ProgressionJson.decode(ProgressionJson.encode(DynamicProgressionSpec.create())));
	}

	@Test
	void problemsAreReportedTogether() {
		var outcome = ValidationProblems.collect(() -> { DynamicProgressionSpec.create()
				.trade(DynamicTrade.sell("self", 9, "minecraft:emerald", 1, 1))
				.quest(DynamicQuest.of("a", "A", "").requires("b").objective(DynamicObjective.obtain("minecraft:dirt", 1)))
				.quest(DynamicQuest.of("b", "B", "").requires("a").objective(DynamicObjective.custom("Bad Id", 1)))
				.advancement(DynamicAdvancement.of("x", "X", "x").withParent("y"))
				.advancement(DynamicAdvancement.of("y", "Y", "y").withParent("x"))
				.validateFor(DynamicContentType.ITEM, false); return null; });
		String all = String.join("\n", outcome.problems());
		assertTrue(all.contains("Trade level"), all);
		assertTrue(all.contains("gives back exactly"), all);
		assertTrue(all.contains("need .profession"), all);
		assertTrue(all.contains("Quest requirements form a loop"), all);
		assertTrue(all.contains("Advancement parents form a loop"), all);
		assertTrue(all.contains("Custom objective id"), all);
	}

	@Test
	void ownerKindChecks() {
		DynamicProgressionSpec spec = DynamicProgressionSpec.create()
				.profession(DynamicProfession.of("Cook"))
				.trade(DynamicTrade.sell("self", 1, "minecraft:bread", 6, 1))
				.quest(DynamicQuest.of("hunt", "Hunt", "").objective(DynamicObjective.kill("self", 2)));
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> spec.validateFor(DynamicContentType.ITEM, false));
		assertTrue(error.getMessage().contains("workstation"), error.getMessage());
		assertThrows(IllegalArgumentException.class, () -> DynamicProgressionSpec.create()
				.quest(DynamicQuest.of("hunt", "Hunt", "").objective(DynamicObjective.kill("self", 2)))
				.validateFor(DynamicContentType.BLOCK, true));
		DynamicProgressionSpec.create().quest(DynamicQuest.of("hunt", "Hunt", "").objective(DynamicObjective.kill("self", 2)))
				.validateFor(DynamicContentType.ENTITY, false);
	}

	@Test
	void lootMatchingAndSinglePickTables() {
		DynamicLoot prefix = DynamicLoot.of("minecraft:chests/village/*", "self", 1, 1, 0.5F);
		assertTrue(prefix.matches("minecraft:chests/village/village_weaponsmith"));
		assertFalse(prefix.matches("minecraft:chests/simple_dungeon"));
		assertTrue(DynamicLoot.of("minecraft:chests/simple_dungeon", "self", 1, 1, 1F).matches("minecraft:chests/simple_dungeon"));
		assertTrue(DynamicLoot.singlePick("minecraft:gameplay/fishing"));
		assertTrue(DynamicLoot.singlePick("minecraft:archaeology/desert_pyramid"));
		assertFalse(DynamicLoot.singlePick("minecraft:entities/zombie"));
		assertThrows(IllegalArgumentException.class, () -> DynamicLoot.of("minecraft:chests/x", "self", 3, 1, 0.5F));
		assertThrows(IllegalArgumentException.class, () -> DynamicLoot.of("not a table", "self", 1, 1, 0.5F));
	}

	@Test
	void referencesAndKeys() {
		assertEquals("lc:gem_table", ProgressionIndex.professionKey("self", "gem_table"));
		assertEquals("lc:other", ProgressionIndex.professionKey("content:other", "gem_table"));
		assertEquals("minecraft:farmer", ProgressionIndex.professionKey("minecraft:farmer", "gem_table"));
		assertEquals("gem_table/a", ProgressionIndex.questKey("a", "gem_table"));
		assertEquals("other/b", ProgressionIndex.questKey("content:other/b", "gem_table"));
		assertEquals("little_chemistry:invented/other/b", ProgressionIndex.parentId("content:other/b", "gem_table").toString());
		assertEquals("little_chemistry:invented/gem_table/a", ProgressionIndex.parentId("a", "gem_table").toString());
		assertEquals("minecraft:story/root", ProgressionIndex.parentId("minecraft:story/root", "gem_table").toString());
		assertEquals("Collect 4 Amethyst Shard", ProgressionDescriptions.objective(DynamicObjective.obtain("minecraft:amethyst_shard", 4), "x"));
		assertEquals("Visit Village plains", ProgressionDescriptions.objective(DynamicObjective.visitStructure("minecraft:village_plains"), "x"));
		assertEquals(List.of(), new DynamicProgressionSpec(null, null, null, null, null).trades());
	}

	@Test
	void robeTexturePaintsJacketAndSleevesOnly() {
		int[] pixels = ProgressionRobe.paint(0x2E4A7A, 0xD8C27A);
		assertEquals(0, pixels[5 * 64 + 5] >>> 24, "head stays transparent");
		assertEquals(0xFF, pixels[50 * 64 + 2] >>> 24, "jacket side is painted");
		assertEquals(0xFFD8C27A, pixels[62 * 64 + 2], "hem is trim");
		assertEquals(0xFF, pixels[30 * 64 + 50] >>> 24, "sleeve is painted");
	}
}
