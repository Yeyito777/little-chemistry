package com.yeyito.littlechemistry.villager;

import com.yeyito.littlechemistry.npc.DynamicNpcSpec;
import com.yeyito.littlechemistry.npc.NpcBrain;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillagerPersonaTest {
	private static VillagerPersona.Facts toolsmith(long seed, int level, List<String> inventions) {
		return new VillagerPersona.Facts(seed, "", "toolsmith", false, level, "taiga", false, inventions);
	}

	@Test
	void sameVillagerAlwaysGetsTheSamePersona() {
		DynamicNpcSpec first = VillagerPersona.spec(toolsmith(42L, 3, List.of()));
		DynamicNpcSpec again = VillagerPersona.spec(toolsmith(42L, 3, List.of()));
		assertEquals(first, again);
		assertEquals("journeyman toolsmith of a taiga village", first.role());
		assertFalse(first.greeting().isEmpty());
		assertFalse(first.returningGreeting().isEmpty());
		assertTrue(first.personality().contains("villager"));
		assertTrue(first.trades().isEmpty() && first.gifts().isEmpty() && !first.follow() && !first.worldKnowledge());
	}

	@Test
	void namesAreStableAndVaried() {
		Set<String> names = new HashSet<>();
		for (long seed = 0; seed < 200; seed++) {
			String name = VillagerNames.name(seed * 7919L, "plains");
			assertEquals(name, VillagerNames.name(seed * 7919L, "plains"));
			assertTrue(name.length() <= DynamicNpcSpec.MAX_NAME);
			names.add(name);
		}
		assertTrue(names.size() > 25, names.toString());
		assertEquals("Mr. Tag", VillagerPersona.name(new VillagerPersona.Facts(1, "Mr. Tag", "farmer", false, 1, "plains",
				false, List.of())));
	}

	@Test
	void professionLevelAndBiomeShapeTheCharacter() {
		DynamicNpcSpec novice = VillagerPersona.spec(toolsmith(5L, 1, List.of()));
		DynamicNpcSpec master = VillagerPersona.spec(toolsmith(5L, 5, List.of()));
		assertEquals(novice.name(), master.name());
		assertNotEquals(novice.role(), master.role());
		assertTrue(master.knowledge().contains("respected"));
		DynamicNpcSpec desert = VillagerPersona.spec(new VillagerPersona.Facts(5L, "", "farmer", false, 2, "desert", false,
				List.of()));
		assertTrue(desert.speakingStyle().contains("sand"));
		assertTrue(desert.goals().contains("wheat"));
		DynamicNpcSpec trader = VillagerPersona.spec(new VillagerPersona.Facts(5L, "", "none", false, 1, "plains", true,
				List.of()));
		assertEquals("wandering trader", trader.role());
		DynamicNpcSpec invented = VillagerPersona.spec(new VillagerPersona.Facts(5L, "", "Glassblower", true, 2, "plains",
				false, List.of()));
		assertTrue(invented.role().startsWith("apprentice glassblower"), invented.role());
	}

	@Test
	void rewardCapsFollowLevel() {
		assertEquals(6, VillagerPersona.rewardCap(toolsmith(1, 1, List.of())));
		assertEquals(32, VillagerPersona.rewardCap(toolsmith(1, 5, List.of())));
		assertEquals(0, VillagerPersona.rewardCap(new VillagerPersona.Facts(1, "", "nitwit", false, 1, "plains", false, List.of())));
		assertEquals(VillagerPersona.UNEMPLOYED_CAP, VillagerPersona.rewardCap(new VillagerPersona.Facts(1, "", "none", false,
				1, "plains", false, List.of())));
		assertEquals(VillagerPersona.WANDERER_CAP, VillagerPersona.rewardCap(new VillagerPersona.Facts(1, "", "none", false,
				1, "plains", true, List.of())));
	}

	@Test
	void knowledgeFavoursTheTradeAndStaysSmall() {
		List<VillagerKnowledge.Invention> inventions = List.of(
				new VillagerKnowledge.Invention("content:stone_greatpick", "Stone Greatpick", "tool", "A huge pick.", Set.of("tool")),
				new VillagerKnowledge.Invention("content:berry_pie", "Berry Pie", "food", "Sweet.", Set.of("food")),
				new VillagerKnowledge.Invention("content:frost_helm", "Frost Helm", "armor", "Cold.", Set.of("armor")),
				new VillagerKnowledge.Invention("content:a", "A", "item", "x", Set.of()),
				new VillagerKnowledge.Invention("content:b", "B", "item", "x", Set.of()),
				new VillagerKnowledge.Invention("content:c", "C", "item", "x", Set.of()),
				new VillagerKnowledge.Invention("content:d", "D", "item", "x", Set.of()),
				new VillagerKnowledge.Invention("content:e", "E", "item", "x".repeat(300), Set.of()));
		List<String> toolsmith = VillagerKnowledge.pick(inventions, "toolsmith", 9L);
		assertTrue(toolsmith.getFirst().startsWith("Stone Greatpick (content:stone_greatpick, tool)"), toolsmith.toString());
		assertTrue(toolsmith.size() <= VillagerKnowledge.ENTRIES);
		assertTrue(toolsmith.stream().allMatch(line -> line.length() < 140));
		assertTrue(VillagerKnowledge.pick(inventions, "armorer", 9L).getFirst().startsWith("Frost Helm"));
		assertTrue(VillagerKnowledge.pick(inventions, "nitwit", 9L).isEmpty());
		assertTrue(VillagerKnowledge.pick(List.of(), "farmer", 9L).isEmpty());
		DynamicNpcSpec spec = VillagerPersona.spec(toolsmith(9L, 2, toolsmith));
		assertTrue(spec.knowledge().contains("content:stone_greatpick"));
	}

	@Test
	void systemPromptStaysSmallAndCarriesTaskAction() {
		DynamicNpcSpec spec = VillagerPersona.spec(toolsmith(9L, 2, List.of("Stone Greatpick (content:stone_greatpick, tool): A huge pick.")));
		String prompt = NpcBrain.systemPrompt(spec, List.of(), "Steve", "", "", 280,
				"- give the player a task: {\"do\":\"task\"}");
		assertTrue(prompt.contains("{\"do\":\"task\"}"));
		assertTrue(prompt.indexOf("\"task\"") < prompt.indexOf("{\"do\":\"end\"}"));
		assertTrue(prompt.length() < 5000, "prompt is " + prompt.length() + " chars");
		var reply = NpcBrain.parse("{\"say\":\"Bring me wheat.\",\"emote\":\"nod\",\"actions\":[{\"do\":\"task\",\"goal\":"
				+ "\"collect\",\"target\":\"minecraft:wheat\",\"count\":20}]}", 280);
		assertEquals("task", reply.actions().getFirst().kind());
		assertEquals("minecraft:wheat", reply.actions().getFirst().data().get("target").getAsString());
	}

	@Test
	void valuesKnowCommonGoods() {
		assertEquals(1.0, VillagerValues.vanilla("emerald", 0, false));
		assertTrue(VillagerValues.vanilla("diamond_pickaxe", 0, true) > VillagerValues.vanilla("iron_pickaxe", 0, true));
		assertEquals(VillagerValues.PRICELESS, VillagerValues.vanilla("bedrock", 0, false));
		assertFalse(VillagerValues.obtainable("zombie_spawn_egg"));
		assertFalse(VillagerValues.obtainable("command_block"));
		assertTrue(VillagerValues.obtainable("wheat"));
		assertTrue(VillagerValues.invented(5) > VillagerValues.invented(0));
	}
}
