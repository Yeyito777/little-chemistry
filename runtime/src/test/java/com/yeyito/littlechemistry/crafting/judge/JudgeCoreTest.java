package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.ai.judge.JudgeAnswers;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JudgeCoreTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (var item : List.of(Items.NETHERITE_SCRAP, Items.GOLD_INGOT, Items.DIRT, Items.SHEARS, Items.COAL, Items.IRON_INGOT)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
						.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 64).build());
			}
		}
	}

	@Test
	void requestsAreCleanedAndKeyedLoosely() {
		assertEquals("coke", JudgeText.requestKey("  Coke! "));
		assertEquals(JudgeText.requestKey("COKE"), JudgeText.requestKey("coke."));
		assertEquals("time stop wand", JudgeText.requestKey("Time-Stop   Wand"));
		assertEquals("a b", JudgeText.request("a\u0000\nb"));
		assertTrue(JudgeText.request("x".repeat(500)).length() <= JudgeText.MAX_REQUEST);
		assertEquals("time_stop_resonator", JudgeText.goalId("Time Stop Resonator"));
	}

	@Test
	void requestKeyIgnoresContextButNotStationItemsOrWish() {
		JudgeRequest coke = new JudgeRequest("lc", "hands", "Hands", null, null, "w2:0=minecraft:coal", "Coke", null, null, null);
		JudgeRequest same = new JudgeRequest("lc", "hands", "Other name", new JsonObject(), null, "w2:0=minecraft:coal",
				"coke!", null, null, null);
		JudgeRequest table = new JudgeRequest("lc", "minecraft:crafting_table", "Table", null, null, "w2:0=minecraft:coal",
				"coke", null, null, null);
		assertEquals(coke.key(), same.key());
		assertFalse(coke.key().equals(table.key()));
		assertTrue(new JudgeRequest("lc", "hands", "", null, null, "k", "  ", null, null, null).surprise());
	}

	@Test
	void modelAnswersParseAndAreBounded() throws IOException {
		Judgement grant = JudgeAnswers.parse("Here you go:\n```json\n{\"verdict\":\"grant\",\"item\":\"minecraft:coal\",\"count\":2,\"reason\":\"Fine.\"}\n```");
		assertEquals(Judgement.Verdict.GRANT, grant.verdict());
		assertEquals(2, grant.count());
		Judgement refuse = JudgeAnswers.parse("{\"verdict\":\"refuse\",\"reason\":\"No heat by hand.\",\"needs\":["
				+ "{\"kind\":\"ingredient\",\"name\":\"Time Stop Resonator\",\"description\":\"rings\"},"
				+ "{\"kind\":\"station\",\"name\":\"Furnace\",\"item\":\"minecraft:furnace\"},"
				+ "{\"kind\":\"weird\",\"name\":\"<script>Thing</script>\"},{\"kind\":\"other\"},"
				+ "{\"kind\":\"other\",\"name\":\"A\"},{\"kind\":\"other\",\"name\":\"B\"}]}");
		assertEquals(4, refuse.needs().size());
		assertEquals("Furnace", refuse.orderedNeeds().getFirst().name());
		assertEquals(Requirement.Kind.OTHER, refuse.needs().get(2).kind());
		assertFalse(refuse.needs().get(2).name().contains("<"));
		assertThrows(IOException.class, () -> JudgeAnswers.parse("no json here"));
		assertThrows(IOException.class, () -> JudgeAnswers.parse("{\"verdict\":\"grant\",\"count\":1}"));
		assertThrows(IOException.class, () -> JudgeAnswers.parse("{\"verdict\":\"grant\",\"item\":\"x\",\"count\":99}"));
	}

	@Test
	void judgementsRoundTrip() {
		Judgement refuse = Judgement.refuse("Needs heat.", List.of(new Requirement(Requirement.Kind.STATION, "Coke Oven",
				null, "A brick oven.", "coke_oven")));
		assertEquals(refuse, Judgement.fromJson(refuse.toJson()));
		Judgement build = Judgement.build("Time Stop Resonator", "A crystal.", 1, "time_stop_resonator", "Ok.");
		assertEquals(build, Judgement.fromJson(build.toJson()));
	}

	@Test
	void storeIsPersistentAndForgetsDeletedContent(@TempDir Path folder) {
		Path file = folder.resolve(JudgementStore.FILE);
		JudgementStore store = new JudgementStore(file).load();
		JudgeRequest request = new JudgeRequest("lc", "hands", "", null, null,
				"w2:0=little_chemistry:ember,1=minecraft:coal", "coke", null, null, null);
		store.put(request, Judgement.grant("coke", 1, "Yes."));
		JudgementStore reloaded = new JudgementStore(file).load();
		assertEquals("coke", reloaded.find(request.key()).item());
		reloaded.forget(java.util.Set.of("other"), key -> JudgeItems.references(key, java.util.Set.of("little_chemistry:ember")));
		assertNull(reloaded.find(request.key()));
	}

	@Test
	void goalsMergeSeedAndReopen(@TempDir Path folder) {
		Path file = folder.resolve(GoalRegistry.FILE);
		GoalRegistry goals = new GoalRegistry(file).load();
		goals.open("Time Stop Resonator", "", "Crafting Table", "", "", List.of("time stop wand"), "player-a");
		Goal merged = goals.open("time stop resonator", "A tuning crystal.", "", "", "", List.of(), "player-b");
		assertEquals("Time Stop Resonator", merged.name());
		assertEquals("A tuning crystal.", merged.description());
		assertEquals(List.of("player-a", "player-b"), merged.askedBy());
		GoalProduce ingot = new GoalProduce("minecraft:netherite_ingot", 1, List.of(
				new GoalProduce.Input("minecraft:netherite_scrap", null, 4), new GoalProduce.Input("minecraft:gold_ingot", null, 4)));
		goals.seed(List.of(new GoalSeed("arc_furnace", "Arc Furnace", "Melts steel.", "Assembler", "workstation", "",
				List.of("minecraft:netherite_ingot"), List.of(ingot), "realism")));
		goals.seed(List.of(new GoalSeed("arc_furnace", "Arc Furnace", "Melts steel.", "Assembler", "workstation", "",
				List.of("minecraft:netherite_ingot"), List.of(ingot), "realism")));
		assertEquals(2, goals.open().size());
		goals.markMade("arc_furnace", "arc_furnace");
		GoalRegistry reloaded = new GoalRegistry(file).load();
		Goal made = reloaded.find("Arc Furnace").orElseThrow();
		assertFalse(made.open());
		assertEquals(List.of(ingot), made.produces());
		reloaded.seed(List.of(new GoalSeed("arc_furnace", "Arc Furnace", "", "", "", "", List.of(), List.of(), "realism")));
		assertFalse(reloaded.find("arc_furnace").orElseThrow().open(), "seeding never reopens a made goal");
		reloaded.reopenMadeBy(java.util.Set.of("arc_furnace"));
		assertTrue(reloaded.find("arc_furnace").orElseThrow().open());
		assertEquals("time_stop_resonator", reloaded.relevant("time wand please", 1).getFirst().id());
	}

	@Test
	void producesMatchExactInputs() {
		GoalProduce ingot = new GoalProduce("minecraft:netherite_ingot", 1, List.of(
				new GoalProduce.Input("minecraft:netherite_scrap", null, 4), new GoalProduce.Input("minecraft:gold_ingot", null, 4)));
		List<ItemStack> exact = List.of(new ItemStack(Items.NETHERITE_SCRAP, 4), new ItemStack(Items.GOLD_INGOT, 2),
				new ItemStack(Items.GOLD_INGOT, 2));
		assertTrue(ingot.matches(exact, stack -> false));
		assertFalse(ingot.matches(List.of(new ItemStack(Items.NETHERITE_SCRAP, 4), new ItemStack(Items.GOLD_INGOT, 3)),
				stack -> false));
		assertFalse(ingot.matches(List.of(new ItemStack(Items.NETHERITE_SCRAP, 4), new ItemStack(Items.GOLD_INGOT, 4),
				new ItemStack(Items.DIRT)), stack -> false));
		assertTrue(ingot.matches(List.of(new ItemStack(Items.NETHERITE_SCRAP, 4), new ItemStack(Items.GOLD_INGOT, 4),
				new ItemStack(Items.SHEARS)), stack -> stack.is(Items.SHEARS)), "the goal tool itself is implied");
		assertEquals(List.of(ingot), GoalProduce.listFromJson(JsonParser.parseString(
				"[" + ingot.toJson() + ",{\"item\":\"x\"}]")));
	}

	@Test
	void itemsKeyIgnoresCountsAndNamesContent() {
		String key = JudgeItems.key(List.of(new ItemStack(Items.COAL, 5), ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT)), 3);
		assertEquals(key, JudgeItems.key(List.of(new ItemStack(Items.COAL, 1), ItemStack.EMPTY, new ItemStack(Items.IRON_INGOT)), 3));
		assertTrue(JudgeItems.references("w3:0=little_chemistry:coke,2=minecraft:coal", java.util.Set.of("little_chemistry:coke")));
		assertFalse(JudgeItems.references("w3:0=little_chemistry:coke_oven", java.util.Set.of("little_chemistry:coke")));
	}

	@Test
	void hooksFilterBeforeAndAfter() {
		JudgeRequest request = new JudgeRequest("lc", "hands", "", null, null, "k", "x", null, null, null);
		assertNull(JudgeHooks.filter(request, null));
		Judgement grant = Judgement.grant("minecraft:coal", 1, "Ok.");
		assertEquals(grant, JudgeHooks.filter(request, grant));
	}

	@Test
	void theStationYouAreAtIsNeverANeed() {
		JudgeRequest hands = new JudgeRequest("lc", "hands", "Bare hands (2x2 inventory grid)", null, null, "w2:", "torch",
				null, null, null);
		assertTrue(com.yeyito.littlechemistry.ai.judge.CraftJudging.isCurrentStation(hands,
				Requirement.station("Bare Hands 2x2 Inventory Grid", null)));
		assertFalse(com.yeyito.littlechemistry.ai.judge.CraftJudging.isCurrentStation(hands,
				Requirement.station("Coke Oven", null)));
		JudgeRequest table = new JudgeRequest("lc", "minecraft:crafting_table", "Crafting Table", null, null, "w3:", "x",
				null, null, null);
		assertTrue(com.yeyito.littlechemistry.ai.judge.CraftJudging.isCurrentStation(table,
				Requirement.station("Crafting Table", "minecraft:crafting_table")));
		assertFalse(com.yeyito.littlechemistry.ai.judge.CraftJudging.isCurrentStation(table,
				new Requirement(Requirement.Kind.INGREDIENT, "Crafting Table", null, "", null)));
	}

	@Test
	void hostsMayGrantNonItems() {
		JudgeRequest bench = new JudgeRequest("lc", "little_chemistry:tinkers_bench", "Bench", null, null, "s:", "x",
				null, null, null);
		JudgeRequest table = new JudgeRequest("lc", "minecraft:crafting_table", "Table", null, null, "s:", "x",
				null, null, null);
		JudgeHooks.grantResolver((request, item) -> request.stationKey().endsWith("tinkers_bench")
				&& item.equals("modifier:test_only") ? item : null);
		assertEquals("modifier:test_only", JudgeHooks.grantable(bench, "modifier:test_only"));
		assertNull(JudgeHooks.grantable(table, "modifier:test_only"));
		assertNull(JudgeHooks.grantable(bench, "modifier:other"));
	}

	@Test
	void offeringsAreCostedExactly() {
		com.google.gson.JsonArray items = com.google.gson.JsonParser.parseString(
				"[{\"item\":\"minecraft:diamond\",\"count\":64},{\"item\":\"minecraft:ghast_tear\",\"count\":2}]")
				.getAsJsonArray();
		JsonObject extra = new JsonObject();
		extra.addProperty(JudgeRequest.COST_FROM_ITEMS, true);
		JudgeRequest bench = new JudgeRequest("lc", "bench", "", null, items, "k", "lifesteal", null, extra, null);
		Judgement grant = Judgement.grant("modifier:vampiric", 1, "Ok.");
		assertTrue(grant.costProblem(bench) != null, "a priced station needs a cost");
		assertNull(grant.withCost(List.of(new Judgement.Cost("minecraft:diamond", 4),
				new Judgement.Cost("minecraft:ghast_tear", 2))).costProblem(bench));
		assertTrue(grant.withCost(List.of(new Judgement.Cost("minecraft:ghast_tear", 3))).costProblem(bench) != null);
		assertTrue(grant.withCost(List.of(new Judgement.Cost("minecraft:emerald", 1))).costProblem(bench) != null);
		assertTrue(grant.withCost(List.of(new Judgement.Cost("minecraft:ghast_tear", 2),
				new Judgement.Cost("minecraft:ghast_tear", 1))).costProblem(bench) != null, "repeated lines add up");
		assertNull(Judgement.refuse("No.", List.of()).costProblem(bench));
		JudgeRequest table = new JudgeRequest("lc", "table", "", null, items, "k", "x", null, null, null);
		assertNull(grant.costProblem(table), "unpriced stations need no cost");
		Judgement priced = grant.withCost(List.of(new Judgement.Cost("minecraft:diamond", 4)));
		assertEquals(priced, Judgement.fromJson(priced.toJson()));
		assertEquals(List.of(), Judgement.refuse("No.", List.of()).withCost(priced.cost()).cost());
	}
}
