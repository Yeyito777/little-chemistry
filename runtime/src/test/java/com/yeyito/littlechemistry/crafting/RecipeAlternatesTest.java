package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RecipeAlternatesTest {
	@BeforeAll
	static void bootstrapMinecraftRegistries() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (Item item : List.of(Items.OAK_PLANKS, Items.SPRUCE_PLANKS, Items.BIRCH_PLANKS, Items.STICK, Items.BONE,
				Items.FLINT, Items.COBBLESTONE, Items.COBBLED_DEEPSLATE)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
						.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 64).build());
			}
		}
	}

	private static final JsonObject CRAFTING = JsonParser.parseString("""
			{"recipeType":"crafting","width":3,"height":1,"grid":[
			 {"slot":0,"itemId":"minecraft:oak_planks"},{"slot":1,"itemId":"minecraft:stick"},
			 {"slot":2,"itemId":"minecraft:oak_planks"}]}""").getAsJsonObject();
	private static final JsonObject WORKSTATION = JsonParser.parseString("""
			{"recipeType":"workstation","processId":"grinding","cacheDiscriminator":"minecraft:bone",
			 "workstation":{"contentId":"little_chemistry:grinder","primaryOutput":{"id":"out","capacity":16}},
			 "ingredients":[{"slot":"material","requiredCount":2,"use":"consume","itemId":"minecraft:bone"},
			                {"slot":"tool","requiredCount":1,"use":"keep","itemId":"minecraft:flint"}]}""")
			.getAsJsonObject();

	private static RecipeAlternates parse(String alternates, JsonObject context, String output) {
		return RecipeAlternates.parse(JsonParser.parseString(alternates), context, 1, 64, List.of(), output,
				name -> null, tag -> tag.equals("minecraft:planks")
						? List.of("minecraft:oak_planks", "minecraft:spruce_planks", "minecraft:birch_planks")
						: List.of());
	}

	@Test
	void craftingVariantsSwapEveryListedSlotTogetherAndSkipTheOriginal() {
		RecipeAlternates alternates = parse("""
				[{"slots":[0,2],"variants":["#minecraft:planks"]},
				 {"slots":[0,2],"variants":["minecraft:spruce_planks"],"outputCount":2}]""", CRAFTING, null);
		assertEquals(2, alternates.entries().size(), "oak repeats the original and spruce repeats the first entry");
		assertEquals(Map.of("0", "minecraft:spruce_planks", "2", "minecraft:spruce_planks"),
				alternates.entries().get(0).replace());
		assertEquals(Map.of("0", "minecraft:birch_planks", "2", "minecraft:birch_planks"),
				alternates.entries().get(1).replace());
		assertEquals(1, alternates.entries().get(0).outputCount());
	}

	@Test
	void craftingGridAlternatesAndMalformedEntries() {
		RecipeAlternates grid = parse("""
				[{"width":1,"height":2,"grid":["minecraft:cobblestone",null]}]""", CRAFTING, null);
		assertEquals(List.of("minecraft:cobblestone", ""), grid.entries().get(0).grid());
		assertThrows(IllegalArgumentException.class, () -> parse("""
				[{"width":2,"height":2,"grid":["minecraft:stick"]}]""", CRAFTING, null), "grid size");
		assertThrows(IllegalArgumentException.class, () -> parse("""
				[{"slot":5,"variants":["minecraft:stick"]}]""", CRAFTING, null), "slot outside the grid");
		assertThrows(IllegalArgumentException.class, () -> parse("""
				[{"slot":0,"variants":["#minecraft:no_such_tag"]}]""", CRAFTING, null), "unknown tag");
		assertThrows(IllegalArgumentException.class, () -> parse("""
				[{"slot":0,"variants":["minecraft:command_block"]}]""", CRAFTING, null), "operator item");
		assertThrows(IllegalArgumentException.class, () -> parse("""
				[{"slot":0,"variants":["minecraft:stick"],"displayName":"x"}]""", CRAFTING, null), "unknown field");
		assertThrows(IllegalArgumentException.class, () -> parse("""
				[{"slot":0,"variants":["minecraft:stick"],"outputCount":65}]""", CRAFTING, null), "count");
		StringBuilder tooMany = new StringBuilder("[");
		for (int index = 0; index < RecipeAlternates.MAX_DECLARED + 1; index++) {
			tooMany.append(index == 0 ? "" : ",").append("{\"slot\":0,\"variants\":[\"minecraft:stick\"]}");
		}
		assertThrows(IllegalArgumentException.class, () -> parse(tooMany + "]", CRAFTING, null), "cap");
		assertThrows(IllegalArgumentException.class, () -> parse("[{\"slot\":0,\"variants\":[\"minecraft:stick\"]}]",
				JsonParser.parseString("{\"recipeType\":\"smelting\",\"ingredient\":{\"itemId\":\"minecraft:bone\"}}")
						.getAsJsonObject(), null), "only crafting and workstation recipes");
		assertTrue(parse("[]", CRAFTING, null).isEmpty());
	}

	@Test
	void anAlternateMayNotGiveBackMoreOfAnIngredientThanItConsumes() {
		// An existing stick result: planks around a stick may not become two sticks out of one.
		IllegalArgumentException duplicated = assertThrows(IllegalArgumentException.class, () -> parse("""
				[{"width":1,"height":1,"grid":["minecraft:stick"],"outputCount":2}]""", CRAFTING, "minecraft:stick"));
		assertTrue(duplicated.getMessage().contains("alternates[0]"), duplicated.getMessage());
		assertEquals(1, parse("""
				[{"width":1,"height":1,"grid":["minecraft:stick"],"outputCount":1}]""", CRAFTING, "minecraft:stick")
				.entries().size());
		// A kept tool can never be the result.
		assertThrows(IllegalArgumentException.class, () -> parse("""
				[{"slot":"material","variants":["minecraft:cobblestone"],"outputCount":1}]""", WORKSTATION,
				"minecraft:flint"));
	}

	@Test
	void workstationAlternatesSwapSlotsAndKeepCountsUsesAndProcess() {
		RecipeAlternates alternates = parse("""
				[{"slot":"material","variants":["minecraft:cobblestone","minecraft:cobbled_deepslate"]},
				 {"inputs":{"tool":"minecraft:stick"},"outputCount":3}]""", WORKSTATION, "minecraft:bone_meal");
		assertEquals(3, alternates.entries().size());
		assertThrows(IllegalArgumentException.class, () -> parse("""
				[{"slot":"fuel","variants":["minecraft:stick"]}]""", WORKSTATION, null), "not a filled slot");

		WorkstationRecipeSignature original = new WorkstationRecipeSignature("grinder", "grinding", "minecraft:bone",
				List.of(new WorkstationRecipeSignature.Ingredient("material", new ItemStack(Items.BONE), 2,
								com.yeyito.littlechemistry.behavior.WorkstationRecipeRequest.IngredientUse.CONSUME),
						new WorkstationRecipeSignature.Ingredient("tool", new ItemStack(Items.FLINT), 1,
								com.yeyito.littlechemistry.behavior.WorkstationRecipeRequest.IngredientUse.KEEP)));
		WorkstationRecipeSignature cobble = RecipeAlternates.workstationSignature(alternates.entries().get(0), original);
		assertNotNull(cobble);
		assertEquals("grinding", cobble.processId());
		assertTrue(cobble.ingredients().get(0).stack().is(Items.COBBLESTONE));
		assertEquals(2, cobble.ingredients().get(0).count());
		assertTrue(cobble.ingredients().get(1).stack().is(Items.FLINT));
		// A real capture of those inputs carries its own discriminator but has the same slot/item/count key.
		WorkstationRecipeSignature captured = new WorkstationRecipeSignature("grinder", "grinding",
				"minecraft:cobblestone", cobble.ingredients());
		assertNotEquals(cobble, captured);
		assertEquals(WorkstationFamilies.key(cobble.ingredients(), null),
				WorkstationFamilies.key(captured.ingredients(), null));

		AiWorkstationRecipe stored = new AiWorkstationRecipe(cobble, "minecraft:bone_meal", 3, new JsonObject(), true);
		assertTrue(stored.isAlternate());
		assertFalse(new AiWorkstationRecipe(original, "minecraft:bone_meal", 3, new JsonObject()).isAlternate());
	}

	@Test
	void craftingSignaturesForBothForms() {
		RecipeSignature original = new RecipeSignature(3, 1, List.of(new ItemStack(Items.OAK_PLANKS),
				new ItemStack(Items.STICK), new ItemStack(Items.OAK_PLANKS)));
		RecipeAlternates alternates = parse("""
				[{"slots":[0,2],"variants":["minecraft:spruce_planks"]},
				 {"width":1,"height":2,"grid":["minecraft:cobblestone","minecraft:stick"]}]""", CRAFTING, null);
		RecipeSignature spruce = RecipeAlternates.craftingSignature(alternates.entries().get(0), original);
		assertEquals(3, spruce.width());
		assertTrue(spruce.ingredients().get(0).is(Items.SPRUCE_PLANKS));
		assertTrue(spruce.ingredients().get(1).is(Items.STICK));
		assertTrue(spruce.ingredients().get(2).is(Items.SPRUCE_PLANKS));
		assertEquals(List.of(CraftingIngredientUse.KEEP), RecipeAlternates.craftingUses(alternates.entries().get(0),
				original, spruce, List.of(CraftingIngredientUse.KEEP)), "same layout keeps the uses");
		RecipeSignature column = RecipeAlternates.craftingSignature(alternates.entries().get(1), original);
		assertEquals(1, column.width());
		assertEquals(2, column.height());
		assertEquals(List.of(), RecipeAlternates.craftingUses(alternates.entries().get(1), original, column,
				List.of(CraftingIngredientUse.KEEP)), "a new layout uses each item's default");
	}
}
