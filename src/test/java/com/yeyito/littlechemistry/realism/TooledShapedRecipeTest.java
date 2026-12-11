package com.yeyito.littlechemistry.realism;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tools anywhere in the grid on top of a vanilla pattern; vanilla items stand in for the LC tools. */
final class TooledShapedRecipeTest {
	private static Item KNIFE;
	private static Item SAW;
	private static Item MALLET;
	private static Item P;
	private static Item S;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		KNIFE = Items.SHEARS;
		SAW = Items.IRON_AXE;
		MALLET = Items.WOODEN_SHOVEL;
		P = Items.OAK_PLANKS;
		S = Items.STICK;
		for (Item item : List.of(Items.OAK_PLANKS, Items.STICK, Items.WOODEN_PICKAXE, Items.DIRT)) {
			bind(item, DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64).build());
		}
		for (Item item : List.of(KNIFE, SAW, MALLET)) {
			bind(item, DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 1)
					.set(DataComponents.MAX_DAMAGE, 3).set(DataComponents.DAMAGE, 0).build());
			tagAsHandTool(item);
		}
	}

	/** Puts a stand-in tool in {@code #little_chemistry:hand_tools} (Holder.Reference.bindTags is package-private). */
	private static void tagAsHandTool(Item item) {
		try {
			Method bindTags = Holder.Reference.class.getDeclaredMethod("bindTags", Collection.class);
			bindTags.setAccessible(true);
			bindTags.invoke(item.builtInRegistryHolder(), List.of(TooledShapedRecipe.HAND_TOOLS));
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void bind(Item item, DataComponentMap components) {
		if (!item.builtInRegistryHolder().areComponentsBound()) item.builtInRegistryHolder().bindComponents(components);
	}

	/** wooden pickaxe: "PPP", " S ", " S " + a knife. */
	private static TooledShapedRecipe pickaxe(Item... tools) {
		ShapedRecipePattern pattern = ShapedRecipePattern.of(
				Map.of('P', Ingredient.of(Items.OAK_PLANKS), 'S', Ingredient.of(Items.STICK)), "PPP", " S ", " S ");
		List<Ingredient> toolIngredients = new ArrayList<>();
		for (Item tool : tools) toolIngredients.add(Ingredient.of(tool));
		return new TooledShapedRecipe(new Recipe.CommonInfo(true),
				new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.EQUIPMENT, ""), pattern,
				new ItemStackTemplate(Items.WOODEN_PICKAXE), toolIngredients);
	}

	private static CraftingInput grid(Item... cells) {
		List<ItemStack> items = new ArrayList<>();
		for (Item cell : cells) items.add(cell == null ? ItemStack.EMPTY : new ItemStack(cell));
		return CraftingInput.of(3, 3, items);
	}

	@Test
	void toolMayLieInAnyFreeCell() {
		TooledShapedRecipe recipe = pickaxe(KNIFE);
		assertTrue(recipe.matchesGrid(grid(P, P, P, null, S, KNIFE, null, S, null)));
		assertTrue(recipe.matchesGrid(grid(P, P, P, KNIFE, S, null, null, S, null)));
		assertTrue(recipe.matchesGrid(grid(P, P, P, null, S, null, KNIFE, S, null)));
	}

	@Test
	void missingOrExtraItemsDoNotMatch() {
		TooledShapedRecipe recipe = pickaxe(KNIFE);
		assertFalse(recipe.matchesGrid(grid(P, P, P, null, S, null, null, S, null)), "no knife");
		assertFalse(recipe.matchesGrid(grid(P, P, P, Items.DIRT, S, KNIFE, null, S, null)), "extra dirt");
		assertFalse(recipe.matchesGrid(grid(P, P, P, Items.DIRT, S, null, null, S, null)), "dirt, no knife");
		assertFalse(recipe.matchesGrid(grid(P, P, null, KNIFE, S, null, null, S, null)), "broken shape");
	}

	@Test
	void twoToolsEachNeedTheirOwnStack() {
		TooledShapedRecipe recipe = pickaxe(KNIFE, SAW);
		assertTrue(recipe.matchesGrid(grid(P, P, P, SAW, S, KNIFE, null, S, null)));
		assertFalse(recipe.matchesGrid(grid(P, P, P, null, S, KNIFE, null, S, null)));
	}

	@Test
	void surplusHandToolsAreIgnoredAndKeptAsTheyWere() {
		TooledShapedRecipe recipe = pickaxe(KNIFE);
		CraftingInput input = grid(P, P, P, MALLET, S, KNIFE, null, S, KNIFE);
		assertTrue(recipe.matchesGrid(input), "knife needed; a mallet and a second knife lying there");
		List<ItemStack> left = recipe.getRemainingItems(input);
		int worn = 0;
		int untouched = 0;
		for (int slot = 0; slot < input.size(); slot++) {
			ItemStack in = input.getItem(slot);
			if (!in.is(KNIFE) && !in.is(MALLET)) {
				assertTrue(left.get(slot).isEmpty(), "planks and sticks are used up");
				continue;
			}
			assertTrue(left.get(slot).is(in.getItem()), "a tool stays in its slot");
			if (left.get(slot).getDamageValue() == 1) worn++;
			else untouched++;
		}
		assertEquals(1, worn, "only the one required knife takes wear");
		assertEquals(2, untouched, "the mallet and the spare knife come back as they were");
		assertFalse(recipe.matchesGrid(grid(P, P, P, MALLET, S, null, null, S, null)), "a mallet is not the knife");
		assertEquals(1, recipe.missingTools(grid(P, P, P, MALLET, S, null, null, S, null)).size(), "still needs the knife");
	}

	@Test
	void namesTheToolsAGridStillNeeds() {
		TooledShapedRecipe recipe = pickaxe(KNIFE, SAW);
		assertEquals(2, recipe.missingTools(grid(P, P, P, null, S, null, null, S, null)).size());
		List<Ingredient> missing = recipe.missingTools(grid(P, P, P, null, S, KNIFE, null, S, null));
		assertEquals(1, missing.size());
		assertTrue(missing.getFirst().test(new ItemStack(SAW)));
		assertTrue(recipe.missingTools(grid(P, P, P, SAW, S, KNIFE, null, S, null)).isEmpty(), "complete");
		assertTrue(recipe.missingTools(grid(P, P, null, null, S, null, null, S, null)).isEmpty(), "other shape");
	}

	@Test
	void layoutPutsToolsInFreeCellsFromTheBottomRight() {
		ShapedRecipePattern layout = TooledShapedRecipe.layout(pickaxe().shape(),
				List.of(Ingredient.of(KNIFE), Ingredient.of(SAW))).orElseThrow();
		assertEquals(3, layout.width());
		assertTrue(layout.ingredients().get(8).orElseThrow().test(new ItemStack(KNIFE)));
		assertTrue(layout.ingredients().get(6).orElseThrow().test(new ItemStack(SAW)));
		ShapedRecipePattern sticks = ShapedRecipePattern.of(Map.of('S', Ingredient.of(Items.STICK)), "S", "S");
		assertEquals(2, TooledShapedRecipe.layout(sticks, List.of(Ingredient.of(KNIFE))).orElseThrow().width());
		ShapedRecipePattern full = ShapedRecipePattern.of(Map.of('P', Ingredient.of(P)), "PPP", "PPP", "PPP");
		assertEquals(Optional.empty(), TooledShapedRecipe.layout(full, List.of(Ingredient.of(KNIFE))));
	}

	@Test
	void toolsWearOneDamagePerCraftAndBreakOnTheLast() {
		ItemStack saw = new ItemStack(SAW);
		ItemStack once = ToolWear.worn(saw);
		assertEquals(1, once.getDamageValue());
		assertEquals(0, saw.getDamageValue(), "the original is untouched");
		assertEquals(2, ToolWear.worn(once).getDamageValue());
		assertTrue(ToolWear.worn(ToolWear.worn(once)).isEmpty(), "breaks at max damage");
		assertEquals(null, ToolWear.remainder(ToolWear.worn(once)));
	}
}
