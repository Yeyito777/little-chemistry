package com.yeyito.littlechemistry.crafting;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.BrewingInput;
import net.minecraft.world.item.crafting.BrewingRecipe;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.PotionIngredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.UUID;

/** One invented vanilla-workstation recipe and, for the stations vanilla drives by recipe type, its native recipe. */
public final class AiStationRecipe {
	private static final float COOKING_EXPERIENCE = 0.1F;
	private static final int COOKING_TIME = 100;

	private final StationSignature signature;
	private final String outputName;
	private final int outputCount;
	private final String visualReferenceDigest;
	private final UUID id;
	private final RecipeHolder<?> holder;

	AiStationRecipe(StationSignature signature, String outputName, int outputCount, String visualReferenceDigest, UUID id) {
		if (outputCount < 1 || outputCount > signature.station().maximumOutput()) {
			throw new IllegalArgumentException(signature.station().displayName() + " output count must be between 1 and "
					+ signature.station().maximumOutput());
		}
		this.signature = signature;
		this.outputName = outputName;
		this.outputCount = outputCount;
		this.visualReferenceDigest = visualReferenceDigest;
		this.id = id;
		Recipe<?> recipe = switch (signature.station()) {
			case BREWING -> new Brewing(this);
			case BLASTING -> new Blasting(this);
			case SMOKING -> new Smoking(this);
			default -> null;
		};
		ResourceKey<Recipe<?>> key = ResourceKey.create(Registries.RECIPE,
				LittleChemistry.id("ai/station/" + signature.station().id() + "/" + id));
		this.holder = recipe == null ? null : new RecipeHolder<>(key, recipe);
	}

	public StationSignature signature() {
		return signature;
	}

	public String outputName() {
		return outputName;
	}

	public int outputCount() {
		return outputCount;
	}

	public String visualReferenceDigest() {
		return visualReferenceDigest;
	}

	UUID id() {
		return id;
	}

	/** The native recipe the RecipeManager serves, or null for stations whose menu computes results itself. */
	RecipeHolder<?> holder() {
		return holder;
	}

	public int cookingTime() {
		return COOKING_TIME;
	}

	public float experience() {
		return COOKING_EXPERIENCE;
	}

	public ItemStack outputStack() {
		DynamicContentDefinition definition = DynamicContentCatalog.find(outputName);
		if (definition == null) return ItemStack.EMPTY;
		ItemStack stack = DynamicContentObjects.createStack(definition);
		if (outputCount > stack.getMaxStackSize()) return ItemStack.EMPTY;
		stack.setCount(outputCount);
		return stack;
	}

	private static final class Brewing extends BrewingRecipe {
		private final AiStationRecipe recipe;

		Brewing(AiStationRecipe recipe) {
			super(PotionIngredient.of(recipe.signature.inputs().get(1).getItem()),
					PotionIngredient.of(recipe.signature.inputs().get(0).getItem()), new ItemStackTemplate(Items.BARRIER));
			this.recipe = recipe;
		}

		@Override
		public boolean matches(BrewingInput input) {
			return recipe.signature.equals(StationSignature.of(VanillaStation.BREWING, List.of(input.reagent(), input.input())));
		}

		@Override
		public ItemStack assemble(BrewingInput input) {
			return recipe.outputStack();
		}
	}

	private static AbstractCookingRecipe.CookingBookInfo book() {
		return new AbstractCookingRecipe.CookingBookInfo(CookingBookCategory.MISC, "");
	}

	private static boolean matches(AiStationRecipe recipe, SingleRecipeInput input) {
		return recipe.signature.equals(StationSignature.of(recipe.signature.station(), List.of(input.item())));
	}

	private static final class Blasting extends BlastingRecipe {
		private final AiStationRecipe recipe;

		Blasting(AiStationRecipe recipe) {
			super(new Recipe.CommonInfo(false), book(), Ingredient.of(recipe.signature.inputs().getFirst().getItem()),
					new ItemStackTemplate(Items.BARRIER), COOKING_EXPERIENCE, COOKING_TIME);
			this.recipe = recipe;
		}

		@Override public boolean matches(SingleRecipeInput input, Level level) { return AiStationRecipe.matches(recipe, input); }
		@Override public ItemStack assemble(SingleRecipeInput input) { return recipe.outputStack(); }
		@Override public boolean isSpecial() { return true; }
		@Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
		@Override public List<RecipeDisplay> display() { return List.of(); }
	}

	private static final class Smoking extends SmokingRecipe {
		private final AiStationRecipe recipe;

		Smoking(AiStationRecipe recipe) {
			super(new Recipe.CommonInfo(false), book(), Ingredient.of(recipe.signature.inputs().getFirst().getItem()),
					new ItemStackTemplate(Items.BARRIER), COOKING_EXPERIENCE, COOKING_TIME);
			this.recipe = recipe;
		}

		@Override public boolean matches(SingleRecipeInput input, Level level) { return AiStationRecipe.matches(recipe, input); }
		@Override public ItemStack assemble(SingleRecipeInput input) { return recipe.outputStack(); }
		@Override public boolean isSpecial() { return true; }
		@Override public PlacementInfo placementInfo() { return PlacementInfo.NOT_PLACEABLE; }
		@Override public List<RecipeDisplay> display() { return List.of(); }
	}
}
