package com.yeyito.littlechemistry.ai.generation;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HostTextTest {
	private static final Predicate<String> ALL = contract -> true;
	private static final Predicate<String> NO_QUESTS_OR_NPC = contract -> !Set.of("quests.md", "npc.md").contains(contract);

	@Test
	void markersKeepTheirTextWhenOfferedAndVanishWithTheirLineOtherwise() {
		String text = """
				Trades and loot: `progression.md`.
				[[quests.md: Quests built around it: `quests.md`.]]
				Loot nodes.[[quests.md:  Quests too.]] End.
				- a
				[[npc.md: - talk: two
				  lines.]]
				- b
				""";
		assertEquals("""
				Trades and loot: `progression.md`.
				Quests built around it: `quests.md`.
				Loot nodes. Quests too. End.
				- a
				- talk: two
				  lines.
				- b
				""", HostText.render(text, ALL));
		assertEquals("""
				Trades and loot: `progression.md`.
				Loot nodes. End.
				- a
				- b
				""", HostText.render(text, NO_QUESTS_OR_NPC));
	}

	@Test
	void engineContractsCarryNoMarkersOnceRenderedAndHideQuestsAndNpcsWhenLeftOut() {
		for (GenerationContracts.Contract contract : GenerationContracts.documents()) {
			String full = HostText.render(contract.content(), ALL);
			assertFalse(full.matches("(?s).*\\[\\[[a-z0-9-]+\\.md:.*"), contract.path());
			if (contract.path().endsWith("/quests.md") || contract.path().endsWith("/npc.md")) continue;
			String fitted = HostText.render(contract.content(), NO_QUESTS_OR_NPC);
			assertFalse(fitted.matches("(?s).*\\b[Qq]uests?\\b.*"), contract.path() + ":\n" + fitted);
			assertFalse(fitted.contains("npc.md"), contract.path());
			assertFalse(fitted.contains("talk to"), contract.path());
		}
	}

	@Test
	void classIndexDropsClassesOnlyServingLeftOutCapabilities() {
		String index = "minecraft\tnet.minecraft.world.entity.npc.villager.Villager\n"
				+ "little_chemistry_runtime\tcom.yeyito.littlechemistry.npc.DynamicNpcSpec\n"
				+ "little_chemistry_runtime\tcom.yeyito.littlechemistry.progression.DynamicQuest\n"
				+ "little_chemistry_runtime\tcom.yeyito.littlechemistry.progression.DynamicQuestStart\n"
				+ "little_chemistry_runtime\tcom.yeyito.littlechemistry.progression.Progression\n";
		assertEquals("minecraft\tnet.minecraft.world.entity.npc.villager.Villager\n"
				+ "little_chemistry_runtime\tcom.yeyito.littlechemistry.progression.Progression\n",
				HostText.classIndex(index, NO_QUESTS_OR_NPC));
		assertEquals(index, HostText.classIndex(index, ALL));
	}

	@Test
	void signatureDigestsDropTypesMembersAndComponentsOfHiddenCapabilities() {
		String digest = """
				# Progression API signatures
				Generated from the running classes; types are simple names.

				record DynamicProgressionSpec(List<DynamicTrade> trades, Map<String, List<DynamicQuest>> byOwner, List<DynamicQuest> quests, String note) {
				  static DynamicProgressionSpec create()
				  static DynamicProgressionSpec quest(DynamicQuest)
				}
				record DynamicQuest(String id, String title) {
				  static DynamicQuest of(String, String, String)
				}
				enum DynamicQuestStart { AUTO, OBTAIN, CODE }
				class Progression {
				  static boolean startQuest(Player, String)
				  static boolean award(Player, String)
				  static void openQuestLog(Player)
				}
				class GeneratedContentBuilder {
				  GeneratedContentBuilder npc(DynamicNpcSpec)
				  GeneratedContentBuilder progression(DynamicProgressionSpec)
				}""";
		String fitted = HostText.signatures(digest, NO_QUESTS_OR_NPC);
		assertEquals("""
				# Progression API signatures
				Generated from the running classes; types are simple names.

				record DynamicProgressionSpec(List<DynamicTrade> trades, String note) {
				  static DynamicProgressionSpec create()
				}
				class Progression {
				  static boolean award(Player, String)
				}
				class GeneratedContentBuilder {
				  GeneratedContentBuilder progression(DynamicProgressionSpec)
				}""", fitted);
		assertEquals(digest, HostText.signatures(digest, ALL));
		assertTrue(HostText.render("intro\n" + digest, NO_QUESTS_OR_NPC).endsWith(fitted));
	}
}
