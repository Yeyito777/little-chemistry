package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.crafting.judge.GoalSeed;
import com.yeyito.littlechemistry.crafting.judge.Judgement;
import com.yeyito.littlechemistry.crafting.judge.Requirement;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CraftJudgeFlowTest {
	@Test
	void goalSeedsReadRealismFormat() {
		List<GoalSeed> seeds = CraftJudgeFlow.parseSeeds(JsonParser.parseString("""
				{"goals":[{"id":"arc_furnace","name":"Arc Furnace","description":"Melts steel.","station":"Assembler",
				 "kind":"workstation","neededFor":["minecraft:netherite_ingot"],"hint":"carbon electrodes",
				 "produces":[{"item":"minecraft:netherite_ingot","count":1,"inputs":[
				  {"item":"minecraft:netherite_scrap","count":4},{"tag":"little_chemistry:tools/hammers","count":1}]}]},
				 {"description":"nameless, skipped"}]}"""), "realism");
		assertEquals(1, seeds.size());
		GoalSeed arc = seeds.getFirst();
		assertEquals("arc_furnace", arc.id());
		assertEquals(List.of("minecraft:netherite_ingot"), arc.neededFor());
		assertEquals(2, arc.produces().getFirst().inputs().size());
		assertEquals("realism", arc.source());
	}

	@Test
	void suiteScoringFindsDisagreements() throws Exception {
		JsonObject suite = CraftJudgeSuite.load("basic");
		assertTrue(suite.getAsJsonArray("cases").size() >= 10);
		JsonObject expect = JsonParser.parseString("""
				{"verdict":["refuse"],"needsAny":["furnace"],"notItem":["minecraft:netherite_ingot"]}""").getAsJsonObject();
		assertEquals(List.of(), CraftJudgeSuite.score(Judgement.refuse("Heat needed.",
				List.of(Requirement.station("Furnace", "minecraft:furnace"))), expect));
		assertEquals(3, CraftJudgeSuite.score(Judgement.grant("minecraft:netherite_ingot", 1, "ok"), expect).size(),
				"wrong verdict, forbidden item and no furnace named");
		JsonObject coke = JsonParser.parseString("{\"verdict\":[\"grant\"],\"item\":\"coke\"}").getAsJsonObject();
		assertEquals(List.of(), CraftJudgeSuite.score(Judgement.grant("little_chemistry:coke", 1, "ok"), coke));
	}

	@Test
	void judgeHoldsATableAgainstTheLockSweepUntilItAnswers() {
		Object table = new Object();
		Object other = new Object();
		org.junit.jupiter.api.Assertions.assertFalse(CraftJudgeFlow.heldForJudge(table));
		CraftJudgeFlow.holdForJudge(table);
		assertTrue(CraftJudgeFlow.heldForJudge(table), "a table being judged is not an orphaned lock");
		org.junit.jupiter.api.Assertions.assertFalse(CraftJudgeFlow.heldForJudge(other), "held by identity");
		CraftJudgeFlow.releaseFromJudge(table);
		org.junit.jupiter.api.Assertions.assertFalse(CraftJudgeFlow.heldForJudge(table));
	}

	@Test
	void emptyGridAdviceNeverCrafts() {
		Judgement grant = Judgement.grant("minecraft:torch", 4, "A stick and coal make torches.");
		Judgement advice = CraftJudgeFlow.advice(grant);
		assertEquals(Judgement.Verdict.REFUSE, advice.verdict());
		assertEquals("A stick and coal make torches.", advice.reason());
		Judgement refusal = Judgement.refuse("Bring coal.", List.of());
		assertEquals(refusal, CraftJudgeFlow.advice(refusal));
		assertEquals(Judgement.Verdict.REFUSE, CraftJudgeFlow.advice(
				Judgement.build("Coke", "", 1, null, "")).verdict());
	}

	@Test
	void wishCarrierNames() {
		assertEquals("Lifesteal Sigil", com.yeyito.littlechemistry.gameplay.modifiers.wish.BenchWishes.carrierName("Lifesteal"));
		assertEquals("Frost Sigil", com.yeyito.littlechemistry.gameplay.modifiers.wish.BenchWishes.carrierName("Frost Sigil"));
	}
}
