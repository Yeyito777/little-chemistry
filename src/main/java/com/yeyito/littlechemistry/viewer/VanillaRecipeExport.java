package com.yeyito.littlechemistry.viewer;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.realism.GatedRecipe;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.display.FurnaceRecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.item.crafting.display.SmithingRecipeDisplay;
import net.minecraft.world.item.crafting.display.StonecutterRecipeDisplay;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Converts the server RecipeManager's recipe displays and fuel components into viewer recipes. */
public final class VanillaRecipeExport {
	/** Vanilla items no longer made by hand ({@link GatedRecipe}): their old ingredients, and where they are made now. */
	public static final String MADE_ELSEWHERE = "little_chemistry:made_elsewhere";

	private VanillaRecipeExport() {
	}

	/** Declares every category in display order, so Little Chemistry tabs sit beside their vanilla twins. */
	public static void declareCategories(ViewerSnapshotBuilder builder) {
		builder.category(ViewerSnapshotBuilder.CRAFTING, "Crafting", ViewerSnapshot.Layout.CRAFTING,
				new ItemStack(Items.CRAFTING_TABLE)).catalyst(new ItemStack(Items.CRAFTING_TABLE));
		builder.category(ViewerSnapshotBuilder.AI_CRAFTING, "AI Crafting", ViewerSnapshot.Layout.CRAFTING,
				new ItemStack(LittleChemistry.WAND_OF_CREATION)).catalyst(new ItemStack(Items.CRAFTING_TABLE));
		builder.category(MADE_ELSEWHERE, "Made Elsewhere", ViewerSnapshot.Layout.WORKSTATION,
				new ItemStack(Items.CRAFTING_TABLE));
		builder.category(ViewerSnapshotBuilder.SMELTING, "Smelting", ViewerSnapshot.Layout.COOKING,
				new ItemStack(Items.FURNACE)).catalyst(new ItemStack(Items.FURNACE));
		builder.category(ViewerSnapshotBuilder.AI_SMELTING, "AI Smelting", ViewerSnapshot.Layout.COOKING,
				new ItemStack(Items.FURNACE)).catalyst(new ItemStack(Items.FURNACE));
		builder.category(ViewerSnapshotBuilder.BLASTING, "Blasting", ViewerSnapshot.Layout.COOKING,
				new ItemStack(Items.BLAST_FURNACE)).catalyst(new ItemStack(Items.BLAST_FURNACE));
		builder.category(ViewerSnapshotBuilder.SMOKING, "Smoking", ViewerSnapshot.Layout.COOKING,
				new ItemStack(Items.SMOKER)).catalyst(new ItemStack(Items.SMOKER));
		builder.category(ViewerSnapshotBuilder.CAMPFIRE, "Campfire Cooking", ViewerSnapshot.Layout.COOKING,
				new ItemStack(Items.CAMPFIRE)).catalyst(new ItemStack(Items.CAMPFIRE))
				.catalyst(new ItemStack(Items.SOUL_CAMPFIRE));
		builder.category(ViewerSnapshotBuilder.STONECUTTING, "Stonecutting", ViewerSnapshot.Layout.SINGLE,
				new ItemStack(Items.STONECUTTER)).catalyst(new ItemStack(Items.STONECUTTER));
		builder.category(ViewerSnapshotBuilder.SMITHING, "Smithing", ViewerSnapshot.Layout.SMITHING,
				new ItemStack(Items.SMITHING_TABLE)).catalyst(new ItemStack(Items.SMITHING_TABLE));
	}

	public static void declareFuelCategory(ViewerSnapshotBuilder builder) {
		builder.category(ViewerSnapshotBuilder.FUEL, "Fuel", ViewerSnapshot.Layout.FUEL, new ItemStack(Items.COAL))
				.catalyst(new ItemStack(Items.FURNACE)).catalyst(new ItemStack(Items.BLAST_FURNACE))
				.catalyst(new ItemStack(Items.SMOKER)).catalyst(new ItemStack(Items.BREWING_STAND));
	}

	public static void exportRecipes(MinecraftServer server, ViewerSnapshotBuilder builder) {
		ContextMap context = SlotDisplayContext.fromLevel(server.overworld());
		FeatureFlagSet features = server.getWorldData().enabledFeatures();
		for (RecipeHolder<?> holder : server.getRecipeManager().getRecipes()) {
			if (SpecialRecipeExport.handles(holder.value())) continue;
			if (holder.value() instanceof GatedRecipe gated) {
				try {
					exportGated(builder, context, holder.id().identifier().toString(), gated);
				} catch (RuntimeException error) {
					LittleChemistry.LOGGER.debug("Recipe viewer skipped {}: {}", holder.id().identifier(), error.toString());
				}
				continue;
			}
			List<RecipeDisplay> displays;
			try {
				displays = holder.value().display();
			} catch (RuntimeException error) {
				continue;
			}
			String id = holder.id().identifier().toString();
			String type = String.valueOf(BuiltInRegistries.RECIPE_TYPE.getKey(holder.value().getType()));
			for (int index = 0; index < displays.size(); index++) {
				RecipeDisplay display = displays.get(index);
				if (!display.isEnabled(features)) continue;
				String recipeId = displays.size() == 1 ? id : id + "#" + index;
				try {
					export(builder, context, recipeId, type, display);
				} catch (RuntimeException error) {
					LittleChemistry.LOGGER.debug("Recipe viewer skipped {}: {}", recipeId, error.toString());
				}
			}
		}
	}

	private static void export(ViewerSnapshotBuilder builder, ContextMap context, String id, String type,
			RecipeDisplay display) {
		if (display instanceof ShapedCraftingRecipeDisplay shaped) {
			builder.category(ViewerSnapshotBuilder.CRAFTING, "Crafting", ViewerSnapshot.Layout.CRAFTING, ItemStack.EMPTY)
					.catalysts(resolve(context, shaped.craftingStation()));
			builder.recipe(new ViewerSnapshot.Recipe(id, ViewerSnapshotBuilder.CRAFTING, shaped.width(), shaped.height(),
					slots(context, shaped.ingredients()), List.of(slot(context, shaped.result())), 0, 0.0F, ""));
		} else if (display instanceof ShapelessCraftingRecipeDisplay shapeless) {
			builder.category(ViewerSnapshotBuilder.CRAFTING, "Crafting", ViewerSnapshot.Layout.CRAFTING, ItemStack.EMPTY)
					.catalysts(resolve(context, shapeless.craftingStation()));
			builder.recipe(new ViewerSnapshot.Recipe(id, ViewerSnapshotBuilder.CRAFTING, 0, 0,
					slots(context, shapeless.ingredients()), List.of(slot(context, shapeless.result())), 0, 0.0F, ""));
		} else if (display instanceof FurnaceRecipeDisplay furnace) {
			String category = switch (type) {
				case "minecraft:blasting" -> ViewerSnapshotBuilder.BLASTING;
				case "minecraft:smoking" -> ViewerSnapshotBuilder.SMOKING;
				case "minecraft:campfire_cooking" -> ViewerSnapshotBuilder.CAMPFIRE;
				default -> ViewerSnapshotBuilder.SMELTING;
			};
			if (!builder.hasCategory(category)) return;
			builder.category(category, "", ViewerSnapshot.Layout.COOKING, ItemStack.EMPTY)
					.catalysts(resolve(context, furnace.craftingStation()));
			builder.recipe(new ViewerSnapshot.Recipe(id, category, 0, 0, List.of(slot(context, furnace.ingredient())),
					List.of(slot(context, furnace.result())), furnace.duration(), furnace.experience(), ""));
		} else if (display instanceof StonecutterRecipeDisplay stonecutter) {
			builder.category(ViewerSnapshotBuilder.STONECUTTING, "Stonecutting", ViewerSnapshot.Layout.SINGLE, ItemStack.EMPTY)
					.catalysts(resolve(context, stonecutter.craftingStation()));
			builder.recipe(new ViewerSnapshot.Recipe(id, ViewerSnapshotBuilder.STONECUTTING, 0, 0,
					List.of(slot(context, stonecutter.input())), List.of(slot(context, stonecutter.result())), 0, 0.0F, ""));
		} else if (display instanceof SmithingRecipeDisplay smithing) {
			builder.category(ViewerSnapshotBuilder.SMITHING, "Smithing", ViewerSnapshot.Layout.SMITHING, ItemStack.EMPTY)
					.catalysts(resolve(context, smithing.craftingStation()));
			builder.recipe(new ViewerSnapshot.Recipe(id, ViewerSnapshotBuilder.SMITHING, 0, 0,
					List.of(slot(context, smithing.template()), slot(context, smithing.base()),
							slot(context, smithing.addition())),
					List.of(slot(context, smithing.result())), 0, 0.0F, ""));
		}
	}

	/**
	 * A gated vanilla item as "ingredients -> result, made at a Rolling Mill": the old recipe's ingredients counted
	 * up rather than laid out in a grid, since the grid no longer makes it.
	 */
	private static void exportGated(ViewerSnapshotBuilder builder, ContextMap context, String id, GatedRecipe gated) {
		for (RecipeDisplay display : gated.recipe().display()) {
			List<SlotDisplay> ingredients;
			SlotDisplay result;
			if (display instanceof ShapedCraftingRecipeDisplay shaped) {
				ingredients = shaped.ingredients();
				result = shaped.result();
			} else if (display instanceof ShapelessCraftingRecipeDisplay shapeless) {
				ingredients = shapeless.ingredients();
				result = shapeless.result();
			} else {
				continue;
			}
			Map<SlotDisplay, Integer> counts = new LinkedHashMap<>();
			for (SlotDisplay ingredient : ingredients) {
				if (!(ingredient instanceof SlotDisplay.Empty)) counts.merge(ingredient, 1, Integer::sum);
			}
			List<ViewerSnapshot.Slot> inputs = new ArrayList<>();
			counts.forEach((ingredient, count) -> {
				List<ItemStack> stacks = resolve(context, ingredient);
				if (!stacks.isEmpty()) inputs.add(new ViewerSnapshot.Slot("", stacks, count, ViewerSnapshot.Use.CONSUME));
			});
			builder.recipe(new ViewerSnapshot.Recipe(id, MADE_ELSEWHERE, 0, 0, inputs, List.of(slot(context, result)),
					0, 0.0F, "made " + gated.where()));
			return;
		}
	}

	/** Every generated item that declares a burn time; native fuels come from {@link StationRecipeExport#exportFuels}. */
	public static void exportFuels(ViewerSnapshotBuilder builder) {
		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
			if (definition.item() == null || definition.item().fuelBurnTicks() <= 0) continue;
			ItemStack stack = DynamicContentObjects.createStack(definition);
			builder.recipe(new ViewerSnapshot.Recipe("fuel/" + LittleChemistry.MOD_ID + ":" + definition.name(),
					ViewerSnapshotBuilder.FUEL, 0, 0, List.of(ViewerSnapshot.Slot.of(List.of(stack))), List.of(),
					definition.item().fuelBurnTicks(), 0.0F, ""));
		}
	}

	private static List<ViewerSnapshot.Slot> slots(ContextMap context, List<SlotDisplay> displays) {
		List<ViewerSnapshot.Slot> slots = new ArrayList<>(displays.size());
		for (SlotDisplay display : displays) slots.add(slot(context, display));
		return slots;
	}

	private static ViewerSnapshot.Slot slot(ContextMap context, SlotDisplay display) {
		return ViewerSnapshot.Slot.of(resolve(context, display));
	}

	private static List<ItemStack> resolve(ContextMap context, SlotDisplay display) {
		if (display == null) return List.of();
		return ViewerSnapshotBuilder.capped(display.resolveForStacks(context));
	}
}
