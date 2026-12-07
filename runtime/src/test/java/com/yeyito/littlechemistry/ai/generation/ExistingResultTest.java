package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.crafting.RecipeOutputs;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ExistingResultTest {
	@BeforeAll
	static void bootstrapMinecraftRegistries() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (var item : List.of(Items.BONE_MEAL, Items.BONE, Items.FLINT, Items.STRING, Items.PAPER,
				Items.OAK_LOG, Items.CLAY_BALL)) {
			bind(item, 64);
		}
		bind(Items.TOTEM_OF_UNDYING, 1);
	}

	private static void bind(net.minecraft.world.item.Item item, int maxStack) {
		if (!item.builtInRegistryHolder().areComponentsBound()) {
			item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
					.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, maxStack).build());
		}
	}

	private static final JsonObject GRINDER = JsonParser.parseString("""
			{"recipeType":"workstation","workstation":{"displayName":"Grinder","primaryOutput":{"id":"out","capacity":16}},
			 "ingredients":[{"slot":"material","requiredCount":1,"use":"consume","itemId":"minecraft:bone"},
			                {"slot":"tool","requiredCount":1,"use":"keep","itemId":"minecraft:flint"}]}
			""").getAsJsonObject();
	private static final JsonObject SCHEMA = JsonParser.parseString("""
			{"type":"object","properties":{"turns":{"type":"integer","minimum":1,"maximum":20}},"required":["turns"]}
			""").getAsJsonObject();

	@Test
	void resolvesRegistryIdsAndRefusesOperatorAndCarrierItems() {
		assertEquals("minecraft:bone_meal", RecipeOutputs.resolveExisting("bone_meal", name -> null));
		assertEquals("minecraft:bone_meal", RecipeOutputs.resolveExisting("Minecraft:Bone_Meal", name -> null));
		assertThrows(IllegalArgumentException.class, () -> RecipeOutputs.resolveExisting("minecraft:command_block",
				name -> null));
		assertThrows(IllegalArgumentException.class, () -> RecipeOutputs.resolveExisting("minecraft:barrier",
				name -> null));
		assertThrows(IllegalArgumentException.class, () -> RecipeOutputs.resolveExisting("minecraft:no_such_thing",
				name -> null));
		assertThrows(IllegalArgumentException.class, () -> RecipeOutputs.resolveExisting("little_chemistry:copper_dust",
				name -> null));
		assertThrows(IllegalArgumentException.class, () -> RecipeOutputs.resolveExisting(" ", name -> null));
	}

	@Test
	void storedOutputsKeepGeneratedNamesAndRegistryIdsApart() {
		assertTrue(RecipeOutputs.isRegistryOutput("minecraft:bone_meal"));
		assertFalse(RecipeOutputs.isRegistryOutput("copper_dust"));
		assertTrue(RecipeOutputs.isValidStoredOutput("copper_dust"));
		assertTrue(RecipeOutputs.isValidStoredOutput("minecraft:bone_meal"));
		assertFalse(RecipeOutputs.isValidStoredOutput("Copper Dust"));
		assertEquals("minecraft/bone_meal", RecipeOutputs.pathSegment("minecraft:bone_meal"));
		assertEquals("little_chemistry:copper_dust", RecipeOutputs.identity("copper_dust"));
		ItemStack meal = RecipeOutputs.stack("minecraft:bone_meal", 6);
		assertTrue(meal.is(Items.BONE_MEAL));
		assertEquals(6, meal.getCount());
		assertTrue(RecipeOutputs.stack("minecraft:totem_of_undying", 2).isEmpty(), "beyond the item's stack size");
		assertTrue(RecipeOutputs.stack("gone_content", 1).isEmpty());
	}

	@Test
	void duplicationNeedsMoreOutThanConsumed() {
		Map<String, Integer> consumed = Map.of("minecraft:oak_log", 3);
		Set<String> present = Set.of("minecraft:oak_log", "minecraft:shears");
		assertNull(RecipeOutputs.duplicationProblem("minecraft:bone_meal", 64, consumed, present));
		assertNull(RecipeOutputs.duplicationProblem("minecraft:oak_log", 1, consumed, present));
		assertNull(RecipeOutputs.duplicationProblem("minecraft:oak_log", 3, consumed, present), "repair-like transform");
		assertTrue(RecipeOutputs.duplicationProblem("minecraft:oak_log", 4, consumed, present).contains("consumes 3"));
		assertTrue(RecipeOutputs.duplicationProblem("minecraft:shears", 1, consumed, present).contains("keeps"));
	}

	@Test
	void tallyCountsConsumedIngredientsPerRecipeKind() {
		JsonObject crafting = JsonParser.parseString("""
				{"recipeType":"crafting","width":2,"height":1,"grid":[
				 {"slot":0,"itemId":"minecraft:shears","defaultIngredientUse":"consume"},
				 {"slot":1,"itemId":"little_chemistry:item","dynamicContentId":"little_chemistry:copper_dust",
				  "defaultIngredientUse":"keep"}]}""").getAsJsonObject();
		ExistingResult.Tally tally = ExistingResult.tally(crafting, List.of(
				com.yeyito.littlechemistry.crafting.CraftingIngredientUse.DAMAGE,
				com.yeyito.littlechemistry.crafting.CraftingIngredientUse.DEFAULT));
		assertEquals(Set.of("minecraft:shears", "little_chemistry:copper_dust"), tally.present());
		assertTrue(tally.consumed().isEmpty());

		ExistingResult.Tally grinder = ExistingResult.tally(GRINDER, List.of());
		assertEquals(Map.of("minecraft:bone", 1), grinder.consumed());
		ExistingResult.Tally smelting = ExistingResult.tally(JsonParser.parseString(
				"{\"recipeType\":\"smelting\",\"ingredient\":{\"itemId\":\"minecraft:clay_ball\"}}").getAsJsonObject(),
				List.of());
		assertEquals(Map.of("minecraft:clay_ball", 1), smelting.consumed());
	}

	@Test
	void workstationExistingResultParsesAndRoutesToItsContract() {
		GenerationRequest request = GenerationRequest.recipe(GRINDER, "Grinds things.", SCHEMA);
		String encoded = "{\"kind\":\"existing\",\"id\":\"minecraft:bone_meal\",\"outputCount\":3,"
				+ "\"recipeData\":{\"turns\":4}}";
		ExistingResult result = WorkspaceGenerationVerifier.parseExisting(JsonParser.parseString(encoded)
				.getAsJsonObject(), request);
		assertEquals("minecraft:bone_meal", result.output());
		assertEquals(3, result.outputCount());
		assertEquals(4, result.recipeData().get("turns").getAsInt());
		assertEquals(ExistingResultContract.PATH, GenerationContracts.contractForResult(request, encoded).path());

		assertThrows(IllegalArgumentException.class, () -> WorkspaceGenerationVerifier.validateContractSelection(request,
				"{\"kind\":\"existing\",\"id\":\"minecraft:bone_meal\",\"outputCount\":3}"), "recipeData required");
		assertThrows(IllegalArgumentException.class, () -> WorkspaceGenerationVerifier.validateContractSelection(request,
				"{\"kind\":\"existing\",\"id\":\"minecraft:bone_meal\",\"outputCount\":17,\"recipeData\":{\"turns\":4}}"),
				"beyond the station's output capacity");
		IllegalArgumentException kept = assertThrows(IllegalArgumentException.class,
				() -> WorkspaceGenerationVerifier.validateContractSelection(request,
						"{\"kind\":\"existing\",\"id\":\"minecraft:flint\",\"outputCount\":1,\"recipeData\":{\"turns\":4}}"));
		assertTrue(kept.getMessage().contains("keeps"));
		assertThrows(IllegalArgumentException.class, () -> WorkspaceGenerationVerifier.validateContractSelection(request,
				"{\"kind\":\"existing\",\"id\":\"minecraft:bone\",\"outputCount\":2,\"recipeData\":{\"turns\":4}}"),
				"two bones out of one");
		IllegalArgumentException extra = assertThrows(IllegalArgumentException.class,
				() -> WorkspaceGenerationVerifier.validateContractSelection(request,
						"{\"kind\":\"existing\",\"id\":\"minecraft:bone_meal\",\"outputCount\":1,"
								+ "\"displayName\":\"Bone Meal\",\"recipeData\":{\"turns\":4}}"));
		assertTrue(extra.getMessage().contains(ExistingResultContract.PATH));
	}

	@Test
	void craftingExistingResultTakesIngredientUses() {
		JsonObject crafting = JsonParser.parseString("""
				{"recipeType":"crafting","width":2,"height":1,"grid":[
				 {"slot":0,"itemId":"minecraft:totem_of_undying","damageable":true,"defaultIngredientUse":"consume"},
				 {"slot":1,"itemId":"minecraft:paper","damageable":false,"defaultIngredientUse":"consume"}]}
				""").getAsJsonObject();
		GenerationRequest request = GenerationRequest.recipe(crafting, null, null);
		ExistingResult result = WorkspaceGenerationVerifier.parseExisting(JsonParser.parseString(
				"{\"kind\":\"existing\",\"id\":\"minecraft:string\",\"outputCount\":4,\"ingredientUses\":{\"0\":\"damage\"}}")
				.getAsJsonObject(), request);
		assertEquals("minecraft:string", result.output());
		assertEquals(com.yeyito.littlechemistry.crafting.CraftingIngredientUse.DAMAGE, result.ingredientUses().get(0));
		// The damaged tool is only used, so it can never be the result.
		assertThrows(IllegalArgumentException.class, () -> WorkspaceGenerationVerifier.parseExisting(
				JsonParser.parseString("{\"kind\":\"existing\",\"id\":\"minecraft:totem_of_undying\",\"outputCount\":1,"
						+ "\"ingredientUses\":{\"0\":\"damage\"}}").getAsJsonObject(), request));
	}

	@Test
	void existingResultsCarryValidatedAlternates() {
		GenerationRequest request = GenerationRequest.recipe(GRINDER, "Grinds things.", SCHEMA);
		ExistingResult result = WorkspaceGenerationVerifier.parseExisting(JsonParser.parseString("""
				{"kind":"existing","id":"minecraft:bone_meal","outputCount":3,"recipeData":{"turns":4},
				 "alternates":[{"inputs":{"material":"minecraft:oak_log"},"outputCount":1}]}""").getAsJsonObject(),
				request);
		assertEquals(1, result.alternates().entries().size());
		assertEquals(Map.of("material", "minecraft:oak_log"), result.alternates().entries().get(0).replace());
		assertThrows(IllegalArgumentException.class, () -> WorkspaceGenerationVerifier.parseExisting(
				JsonParser.parseString("""
						{"kind":"existing","id":"minecraft:bone_meal","outputCount":3,"recipeData":{"turns":4},
						 "alternates":[{"inputs":{"material":"minecraft:bone_meal"},"outputCount":2}]}""").getAsJsonObject(),
				request), "an alternate may not duplicate");
		assertThrows(IllegalArgumentException.class, () -> WorkspaceGenerationVerifier.parseExisting(
				JsonParser.parseString("""
						{"kind":"existing","id":"minecraft:bone_meal","outputCount":3,"recipeData":{"turns":4},
						 "alternates":[{"inputs":{"fuel":"minecraft:oak_log"}}]}""").getAsJsonObject(), request));
		assertTrue(WorkspaceGenerationVerifier.parseExisting(JsonParser.parseString(
				"{\"kind\":\"existing\",\"id\":\"minecraft:bone_meal\",\"outputCount\":3,\"recipeData\":{\"turns\":4}}")
				.getAsJsonObject(), request).alternates().isEmpty());
	}

	@Test
	void promptOffersTheExistingKindWithoutNewLines() {
		String prompt = GenerationRequest.recipe(GRINDER, "Grinds things.", SCHEMA).userPrompt();
		assertTrue(prompt.contains("|entity|existing\""));
		assertTrue(prompt.contains("or an existing item when the recipe plainly makes one that already exists"));
	}
}
