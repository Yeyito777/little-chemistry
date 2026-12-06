package com.yeyito.littlechemistry.villager;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.progression.DynamicObjective;
import com.yeyito.littlechemistry.progression.DynamicObjectiveKind;
import com.yeyito.littlechemistry.progression.DynamicQuestStart;
import com.yeyito.littlechemistry.progression.PersonalQuest;
import com.yeyito.littlechemistry.progression.PersonalQuests;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VillagerQuestRulesTest {
	/** A small fake world: a few vanilla items/creatures/places and one invention. */
	static final VillagerQuestRules.World WORLD = new VillagerQuestRules.World() {
		private final Map<String, VillagerQuestRules.Item> items = Map.of(
				"minecraft:wheat", fakeItem("minecraft:wheat", "Wheat", false, 64, true, 0.05),
				"minecraft:emerald", fakeItem("minecraft:emerald", "Emerald", false, 64, false, 1),
				"minecraft:diamond", fakeItem("minecraft:diamond", "Diamond", false, 64, false, 4),
				"minecraft:bread", fakeItem("minecraft:bread", "Bread", false, 64, true, 0.2),
				"minecraft:iron_pickaxe", fakeItem("minecraft:iron_pickaxe", "Iron Pickaxe", false, 1, true, 2),
				"minecraft:oak_log", fakeItem("minecraft:oak_log", "Oak Log", true, 64, false, 0.05),
				"minecraft:bedrock", new VillagerQuestRules.Item("minecraft:bedrock", "Bedrock", true, 64, false, false,
						VillagerValues.PRICELESS, false),
				"content:stone_greatpick", fakeItem("content:stone_greatpick", "Stone Greatpick", false, 1, true, 4));
		private final Map<String, VillagerQuestRules.Creature> creatures = Map.of(
				"minecraft:zombie", new VillagerQuestRules.Creature("minecraft:zombie", "Zombie", VillagerQuestRules.CreatureKind.HOSTILE),
				"minecraft:villager", new VillagerQuestRules.Creature("minecraft:villager", "Villager", VillagerQuestRules.CreatureKind.NOT_A_CREATURE),
				"minecraft:wither", new VillagerQuestRules.Creature("minecraft:wither", "Wither", VillagerQuestRules.CreatureKind.HOSTILE),
				"minecraft:cow", new VillagerQuestRules.Creature("minecraft:cow", "Cow", VillagerQuestRules.CreatureKind.PASSIVE),
				"minecraft:armor_stand", new VillagerQuestRules.Creature("minecraft:armor_stand", "Armor Stand", VillagerQuestRules.CreatureKind.NOT_A_CREATURE));

		@Override
		public VillagerQuestRules.Item item(String id) {
			return items.get(id);
		}

		@Override
		public VillagerQuestRules.Creature creature(String id) {
			return creatures.get(id);
		}

		@Override
		public boolean biome(String id) {
			return Set.of("minecraft:desert", "minecraft:mushroom_fields").contains(id);
		}

		@Override
		public boolean structure(String id) {
			return Set.of("minecraft:pillager_outpost", "minecraft:ancient_city").contains(id);
		}

		@Override
		public boolean dimension(String id) {
			return Set.of("minecraft:overworld", "minecraft:the_nether", "minecraft:the_end").contains(id);
		}
	};

	private static VillagerQuestRules.Item fakeItem(String id, String name, boolean block, int stack, boolean craftable,
			double value) {
		return new VillagerQuestRules.Item(id, name, block, stack, craftable, true, value, true);
	}

	private static final VillagerQuestRules.Giver FARMER = new VillagerQuestRules.Giver("Alma the Farmer", "task_a1", 6);

	private static VillagerQuestRules.Result build(String json) {
		return build(json, FARMER);
	}

	private static VillagerQuestRules.Result build(String json, VillagerQuestRules.Giver giver) {
		return VillagerQuestRules.build((JsonObject) JsonParser.parseString(json), giver, WORLD);
	}

	@Test
	void deliveryQuestEndsWithReturnToGiver() {
		var result = build("{\"do\":\"task\",\"title\":\"Wheat for the Mill\",\"about\":\"The mill is empty.\","
				+ "\"goal\":\"collect\",\"target\":\"wheat\",\"count\":20,\"reward\":\"minecraft:emerald\",\"rewardCount\":3}");
		assertTrue(result.ok(), result.error());
		var quest = result.quest();
		assertEquals("task_a1", quest.id());
		assertEquals("Wheat for the Mill", quest.title());
		assertEquals(DynamicQuestStart.CODE, quest.start());
		assertTrue(quest.consumeItems());
		assertEquals(2, quest.objectives().size());
		assertEquals(DynamicObjective.obtain("minecraft:wheat", 20), quest.objectives().getFirst());
		DynamicObjective back = quest.objectives().get(1);
		assertEquals(DynamicObjectiveKind.CUSTOM, back.kind());
		assertEquals(PersonalQuests.RETURN, back.target());
		assertEquals("Return to Alma the Farmer", back.label());
		assertEquals("minecraft:emerald", quest.rewards().getFirst().item());
		assertEquals(3, quest.rewards().getFirst().count());
		assertTrue(result.changes().isEmpty());
	}

	@Test
	void unknownAndUnobtainableTargetsAreRefused() {
		assertFalse(build("{\"goal\":\"collect\",\"target\":\"minecraft:unobtainium\",\"count\":1}").ok());
		assertFalse(build("{\"goal\":\"collect\",\"target\":\"minecraft:bedrock\",\"count\":1}").ok());
		assertFalse(build("{\"goal\":\"dance\",\"target\":\"minecraft:wheat\"}").ok());
		assertFalse(build("{\"goal\":\"collect\"}").ok());
		assertFalse(build("{\"goal\":\"collect\",\"target\":\"content:not_invented\"}").ok());
		assertFalse(build("{\"goal\":\"collect\",\"target\":\"wheat\",\"reward\":\"minecraft:bedrock\"}").ok());
		assertFalse(build("{\"goal\":\"collect\",\"target\":\"wheat\",\"reward\":\"minecraft:nope\"}").ok());
	}

	@Test
	void absurdKillsAreRefused() {
		assertTrue(build("{\"goal\":\"kill\",\"target\":\"minecraft:zombie\",\"count\":5}").ok());
		String villager = build("{\"goal\":\"kill\",\"target\":\"minecraft:villager\",\"count\":1}").error();
		assertTrue(villager.contains("never"), villager);
		assertTrue(build("{\"goal\":\"kill\",\"target\":\"minecraft:wither\"}").error().contains("beyond"));
		assertFalse(build("{\"goal\":\"kill\",\"target\":\"minecraft:armor_stand\"}").ok());
		assertFalse(build("{\"goal\":\"kill\",\"target\":\"minecraft:wheat\"}").ok());
	}

	@Test
	void countsAreClampedAndTargetsChecked() {
		var result = build("{\"goal\":\"kill\",\"target\":\"zombie\",\"count\":500}");
		assertTrue(result.ok());
		assertEquals(16, result.quest().objectives().getFirst().count());
		assertFalse(result.changes().isEmpty());
		var tools = build("{\"goal\":\"collect\",\"target\":\"minecraft:iron_pickaxe\",\"count\":10}");
		assertEquals(3, tools.quest().objectives().getFirst().count());
		assertFalse(build("{\"goal\":\"craft\",\"target\":\"minecraft:diamond\",\"count\":1}").ok());
		assertTrue(build("{\"goal\":\"craft\",\"target\":\"minecraft:bread\",\"count\":4}").ok());
		assertFalse(build("{\"goal\":\"place\",\"target\":\"minecraft:wheat\",\"count\":4}").ok());
		assertTrue(build("{\"goal\":\"place\",\"target\":\"minecraft:oak_log\",\"count\":4}").ok());
	}

	@Test
	void visitsResolveScopes() {
		var desert = build("{\"goal\":\"visit\",\"target\":\"desert\"}");
		assertEquals("biome:minecraft:desert", desert.quest().objectives().getFirst().target());
		var nether = build("{\"goal\":\"visit\",\"target\":\"nether\"}");
		assertEquals("dimension:minecraft:the_nether", nether.quest().objectives().getFirst().target());
		var outpost = build("{\"goal\":\"visit\",\"target\":\"structure:minecraft:pillager_outpost\"}");
		assertEquals("structure:minecraft:pillager_outpost", outpost.quest().objectives().getFirst().target());
		assertFalse(build("{\"goal\":\"visit\",\"target\":\"biome:minecraft:moon\"}").ok());
		assertFalse(build("{\"goal\":\"visit\",\"target\":\"overworld\"}").ok());
	}

	@Test
	void rewardsAreCappedByWorkAndLevel() {
		// Bringing 1 wheat is worth little: a 20-emerald reward is lowered to what any task pays.
		var tiny = build("{\"goal\":\"collect\",\"target\":\"wheat\",\"count\":1,\"reward\":\"emerald\",\"rewardCount\":20}");
		assertTrue(tiny.ok());
		assertEquals(VillagerQuestRules.ANY_TASK_PAY, tiny.quest().rewards().getFirst().count());
		assertTrue(tiny.changes().getFirst().contains("lowered"));
		// A diamond is worth more than the whole task may pay: refused, emeralds suggested.
		var diamond = build("{\"goal\":\"collect\",\"target\":\"wheat\",\"count\":1,\"reward\":\"diamond\"}");
		assertFalse(diamond.ok());
		assertTrue(diamond.error().contains("emeralds"));
		// Hard work is still capped by the giver's level.
		var hard = build("{\"goal\":\"visit\",\"target\":\"structure:minecraft:ancient_city\",\"reward\":\"emerald\","
				+ "\"rewardCount\":40}");
		assertEquals(6, hard.quest().rewards().getFirst().count());
		var master = build("{\"goal\":\"visit\",\"target\":\"structure:minecraft:ancient_city\",\"reward\":\"emerald\","
				+ "\"rewardCount\":40}", new VillagerQuestRules.Giver("Bram the Toolsmith", "task_b", 32));
		assertEquals(14, master.quest().rewards().getFirst().count());
		assertTrue(master.rewardValue() <= VillagerQuestRules.rewardCap(master.effort(), 32));
	}

	@Test
	void payTheModelHearsIsThePayTheServerAllows() {
		// The release smoke test: three emeralds for a small errand was cut to two. Any task now pays the stated amount.
		var errand = build("{\"goal\":\"collect\",\"target\":\"wheat\",\"count\":10,\"reward\":\"emerald\","
				+ "\"rewardCount\":3}");
		assertEquals(3, errand.quest().rewards().getFirst().count());
		assertTrue(errand.changes().isEmpty(), errand.changes().toString());
		assertEquals("", VillagerQuestRules.correction(errand.changes(), List.of("bring me 10 Wheat"), "3 Emeralds"));
		// Every number in the pay line is exactly what the rules allow for that work.
		VillagerQuestRules.Giver master = new VillagerQuestRules.Giver("Bram the Toolsmith", "task_b", 32);
		String line = VillagerQuestRules.payLine(32);
		var hunt = build("{\"goal\":\"kill\",\"target\":\"zombie\",\"count\":8,\"reward\":\"emerald\",\"rewardCount\":64}",
				master);
		var trip = build("{\"goal\":\"visit\",\"target\":\"biome:desert\",\"reward\":\"emerald\",\"rewardCount\":64}", master);
		var nether = build("{\"goal\":\"visit\",\"target\":\"dimension:the_nether\",\"reward\":\"emerald\","
				+ "\"rewardCount\":64}", master);
		assertTrue(line.startsWith("up to 3 emeralds for any task"), line);
		assertTrue(line.contains("defeating 8 zombies: " + hunt.quest().rewards().getFirst().count() + ","), line);
		assertTrue(line.contains("another biome: " + trip.quest().rewards().getFirst().count() + ","), line);
		assertTrue(line.contains("to the Nether: " + nether.quest().rewards().getFirst().count() + ","), line);
		assertTrue(line.endsWith("never more than 32"), line);
		// A giver whose own limit is the smallest pay hears just that.
		assertEquals("up to 2 emeralds for any task", VillagerQuestRules.payLine(2));
		assertTrue(VillagerQuestRules.payLine(6).contains("to the Nether: 6"));
	}

	@Test
	void changedTermsAreRestatedInTheGiversVoice() {
		var lowered = build("{\"goal\":\"collect\",\"target\":\"wheat\",\"count\":20,\"reward\":\"emerald\","
				+ "\"rewardCount\":5}");
		assertEquals(3, lowered.quest().rewards().getFirst().count());
		String said = VillagerQuestRules.correction(lowered.changes(), List.of(VillagerQuestRules.spokenObjective(
				DynamicObjectiveKind.OBTAIN, 20, "Wheat")), VillagerQuestRules.spoken(3, "Emerald"));
		assertEquals("Hm, let me be fair about it: bring me 20 Wheat, and I can pay 3 Emeralds for that.", said);
		var unpaid = build("{\"goal\":\"kill\",\"target\":\"zombie\",\"count\":4}");
		String named = VillagerQuestRules.correction(unpaid.changes(), List.of(VillagerQuestRules.spokenObjective(
				DynamicObjectiveKind.KILL, 4, "Zombie")), "3 Emeralds");
		assertEquals("So: defeat 4 Zombies, and I'll pay you 3 Emeralds.", named);
		var counted = build("{\"goal\":\"kill\",\"target\":\"zombie\",\"count\":50,\"reward\":\"emerald\","
				+ "\"rewardCount\":1}");
		String recount = VillagerQuestRules.correction(counted.changes(), List.of("defeat 16 Zombies", "go to Desert"),
				"1 Emerald");
		assertEquals("Let me put it plainly: defeat 16 Zombies and go to Desert, and I'll pay 1 Emerald.", recount);
		for (String line : List.of(said, named, recount)) assertFalse(line.toLowerCase().contains("game"), line);
		assertEquals("3 Glass", VillagerQuestRules.spoken(3, "Glass"));
		assertEquals("16 Coal", VillagerQuestRules.spoken(16, "Coal"));
		assertEquals("4 Iron Ingots", VillagerQuestRules.spoken(4, "Iron Ingot"));
		assertEquals("make 2 trades", VillagerQuestRules.spokenObjective(DynamicObjectiveKind.TRADE, 2, "any"));
		assertEquals("use Bell 3 times", VillagerQuestRules.spokenObjective(DynamicObjectiveKind.USE, 3, "Bell"));
	}

	@Test
	void missingRewardDefaultsToEmeraldsAndNoGiverMeansNoQuest() {
		var result = build("{\"goal\":\"kill\",\"target\":\"minecraft:zombie\",\"count\":4}");
		assertEquals("minecraft:emerald", result.quest().rewards().getFirst().item());
		assertTrue(result.quest().rewards().getFirst().count() >= 1);
		assertFalse(build("{\"goal\":\"kill\",\"target\":\"zombie\"}",
				new VillagerQuestRules.Giver("Nit", "task_c", 0)).ok());
	}

	@Test
	void inventionsCanBeTargetsAndRewards() {
		var result = build("{\"goal\":\"craft\",\"target\":\"content:stone_greatpick\",\"count\":1,"
				+ "\"reward\":\"emerald\",\"rewardCount\":4}");
		assertTrue(result.ok(), result.error());
		assertEquals("content:stone_greatpick", result.quest().objectives().getFirst().target());
		assertEquals("content:stone_greatpick", result.quest().icon());
	}

	@Test
	void severalGoalsAndRewards() {
		var result = build("{\"title\":\"Harvest Help\",\"goals\":[{\"goal\":\"collect\",\"target\":\"wheat\",\"count\":10},"
				+ "{\"goal\":\"kill\",\"target\":\"cow\",\"count\":2}],\"rewards\":[{\"item\":\"emerald\",\"count\":1},"
				+ "{\"item\":\"bread\",\"count\":3}]}");
		assertTrue(result.ok(), result.error());
		assertEquals(3, result.quest().objectives().size());
		assertEquals(2, result.quest().rewards().size());
		assertFalse(build("{\"goals\":[{\"goal\":\"collect\",\"target\":\"wheat\"},{\"goal\":\"collect\",\"target\":"
				+ "\"wheat\"},{\"goal\":\"collect\",\"target\":\"wheat\"},{\"goal\":\"collect\",\"target\":\"wheat\"}]}").ok());
	}

	@Test
	void personalQuestSurvivesJson() {
		var quest = build("{\"title\":\"Wheat\",\"goal\":\"collect\",\"target\":\"wheat\",\"count\":20,"
				+ "\"reward\":\"emerald\",\"rewardCount\":2}").quest();
		PersonalQuest personal = new PersonalQuest(quest, "Alma the Farmer", "uuid", 3, 10, -1);
		PersonalQuest read = PersonalQuest.fromJson(personal.toJson());
		assertEquals(personal, read);
		assertNull(VillagerQuestRules.kind("sing"));
	}
}
