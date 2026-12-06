package com.yeyito.littlechemistry.crafting;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.behavior.WorkstationRecipeRequest;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.viewer.ViewerSnapshot;
import com.yeyito.littlechemistry.viewer.ViewerSnapshotBuilder;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Exports the server's invented crafting, smelting, and workstation recipes into the recipe viewer snapshot. */
public final class AiRecipeViewerExport {
	private AiRecipeViewerExport() {
	}

	public static void export(AiCraftingManager manager, ViewerSnapshotBuilder builder) {
		if (manager == null) return;
		int index = 0;
		for (AiCraftingRecipe recipe : manager.viewerCraftingRecipes().values()) {
			index++;
			ItemStack output = recipe.outputStack();
			if (output.isEmpty()) continue;
			RecipeSignature signature = recipe.signature();
			List<ItemStack> ingredients = signature.ingredients();
			List<CraftingIngredientUse> uses = recipe.ingredientUses();
			List<ViewerSnapshot.Slot> inputs = new ArrayList<>(ingredients.size());
			for (int slot = 0; slot < ingredients.size(); slot++) {
				ItemStack ingredient = ingredients.get(slot);
				inputs.add(ingredient.isEmpty() ? ViewerSnapshot.Slot.EMPTY
						: new ViewerSnapshot.Slot("", List.of(ingredient.copyWithCount(1)), 1, use(uses.get(slot))));
			}
			builder.recipe(new ViewerSnapshot.Recipe(
					LittleChemistry.MOD_ID + ":ai_crafting/" + RecipeOutputs.pathSegment(recipe.outputName()) + "/" + index,
					ViewerSnapshotBuilder.AI_CRAFTING, signature.width(), signature.height(), inputs,
					List.of(new ViewerSnapshot.Slot("", List.of(output), output.getCount(), ViewerSnapshot.Use.DEFAULT)),
					0, 0.0F, ""));
		}

		index = 0;
		for (AiSmeltingRecipe recipe : manager.viewerSmeltingRecipes().values()) {
			index++;
			if (!recipe.outputAvailable()) continue;
			ItemStack output = recipe.assemble(null);
			builder.recipe(new ViewerSnapshot.Recipe(
					LittleChemistry.MOD_ID + ":ai_smelting/" + RecipeOutputs.pathSegment(recipe.outputName()) + "/" + index,
					ViewerSnapshotBuilder.AI_SMELTING, 0, 0,
					List.of(ViewerSnapshot.Slot.of(List.of(recipe.signature().ingredient().copyWithCount(1)))),
					List.of(new ViewerSnapshot.Slot("", List.of(output), output.getCount(), ViewerSnapshot.Use.DEFAULT)),
					recipe.cookingTime(), recipe.experience(), ""));
		}

		exportStations(manager, builder);

		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
			if (definition.workstation() == null) continue;
			builder.workstationCategory(definition.name(), definition.displayName(),
					DynamicContentObjects.createStack(definition));
		}
		// Inherited recipes first: a family member lists every recipe it shares, except for inputs it has a working
		// recipe of its own for (its own is the one that runs, WorkstationFamilies.runs).
		Map<String, java.util.Set<WorkstationFamilies.Key>> own = new java.util.HashMap<>();
		for (Map.Entry<WorkstationRecipeSignature, AiWorkstationRecipe> entry : manager.viewerWorkstationRecipes().entrySet()) {
			AiWorkstationRecipe recipe = entry.getValue();
			if (recipe.isRejected() || recipe.outputStack().isEmpty()) continue;
			own.computeIfAbsent(entry.getKey().workstationName(), name -> new java.util.HashSet<>())
					.add(WorkstationFamilies.key(entry.getKey().ingredients(), null));
		}
		exportInherited(manager, builder, own);
		index = 0;
		for (Map.Entry<WorkstationRecipeSignature, AiWorkstationRecipe> entry : manager.viewerWorkstationRecipes().entrySet()) {
			index++;
			AiWorkstationRecipe recipe = entry.getValue();
			if (recipe.isRejected()) continue;
			WorkstationRecipeSignature signature = entry.getKey();
			DynamicContentDefinition workstation = DynamicContentCatalog.find(signature.workstationName());
			if (workstation == null || workstation.workstation() == null) continue;
			ItemStack output = recipe.outputStack();
			if (output.isEmpty()) continue;
			List<ViewerSnapshot.Slot> inputs = new ArrayList<>();
			for (WorkstationRecipeSignature.Ingredient ingredient : signature.ingredients()) {
				inputs.add(new ViewerSnapshot.Slot(ingredient.slotId(), List.of(ingredient.stack().copyWithCount(1)),
						ingredient.count(), use(ingredient.use())));
			}
			String outputSlot = workstation.workstation().primaryOutputSlot().id();
			builder.recipe(new ViewerSnapshot.Recipe(
					LittleChemistry.MOD_ID + ":workstation/" + signature.workstationName() + "/" + index,
					ViewerSnapshotBuilder.WORKSTATION_PREFIX + signature.workstationName(), 0, 0, inputs,
					List.of(new ViewerSnapshot.Slot(outputSlot, List.of(output), output.getCount(), ViewerSnapshot.Use.DEFAULT)),
					0, 0.0F, signature.processId()));
		}
	}

	private static void exportInherited(AiCraftingManager manager, ViewerSnapshotBuilder builder,
			Map<String, java.util.Set<WorkstationFamilies.Key>> own) {
		for (DynamicContentDefinition child : DynamicContentCatalog.definitions()) {
			if (child.workstation() == null || child.workstation().recipesFrom().isEmpty()) continue;
			java.util.Set<WorkstationFamilies.Key> keys =
					new java.util.HashSet<>(own.getOrDefault(child.name(), java.util.Set.of()));
			int capacity = child.workstation().primaryOutputSlot().maxStack();
			String outputSlot = child.workstation().primaryOutputSlot().id();
			int index = 0;
			for (WorkstationFamilies.Link link : WorkstationFamilies.ancestors(child, DynamicContentCatalog::find)) {
				Map<String, String> toChild = WorkstationFamilies.invert(link.childToAncestor());
				for (AiWorkstationRecipe recipe : manager.familyRecipes(link.ancestor().name()).values()) {
					if (recipe.isRejected() || recipe.outputCount() > capacity) continue;
					ItemStack output = recipe.outputStack();
					if (output.isEmpty()) continue;
					List<WorkstationRecipeSignature.Ingredient> translated = new ArrayList<>();
					for (WorkstationRecipeSignature.Ingredient ingredient : recipe.signature().ingredients()) {
						String slot = toChild.get(ingredient.slotId());
						if (slot == null) {
							translated = null;
							break;
						}
						translated.add(new WorkstationRecipeSignature.Ingredient(slot, ingredient.stack(),
								ingredient.count(), ingredient.use()));
					}
					if (translated == null || !keys.add(WorkstationFamilies.key(translated, null))) continue;
					List<ViewerSnapshot.Slot> inputs = new ArrayList<>();
					for (WorkstationRecipeSignature.Ingredient ingredient : translated) {
						inputs.add(new ViewerSnapshot.Slot(ingredient.slotId(), List.of(ingredient.stack().copyWithCount(1)),
								ingredient.count(), use(ingredient.use())));
					}
					index++;
					builder.recipe(new ViewerSnapshot.Recipe(
							LittleChemistry.MOD_ID + ":workstation/" + child.name() + "/shared/" + index,
							ViewerSnapshotBuilder.WORKSTATION_PREFIX + child.name(), 0, 0, inputs,
							List.of(new ViewerSnapshot.Slot(outputSlot, List.of(output), output.getCount(),
									ViewerSnapshot.Use.DEFAULT)),
							0, 0.0F, recipe.signature().processId()));
				}
			}
		}
	}

	private static void exportStations(AiCraftingManager manager, ViewerSnapshotBuilder builder) {
		for (AiStationRecipe recipe : manager.stations().all()) {
			ItemStack output = recipe.outputStack();
			if (output.isEmpty()) continue;
			VanillaStation station = recipe.signature().station();
			String category = ViewerSnapshotBuilder.AI_STATION_PREFIX + station.id();
			ItemStack block = new ItemStack(station.block());
			builder.category(category, "AI " + station.displayName(), layout(station), block).catalyst(block);
			List<ViewerSnapshot.Slot> inputs = new ArrayList<>();
			List<ItemStack> stacks = recipe.signature().inputs();
			for (int slot = 0; slot < stacks.size(); slot++) {
				ItemStack stack = stacks.get(slot);
				inputs.add(stack.isEmpty() ? ViewerSnapshot.Slot.EMPTY : new ViewerSnapshot.Slot(
						station.slots().get(slot), List.of(stack), 1, ViewerSnapshot.Use.DEFAULT));
			}
			boolean cooking = layout(station) == ViewerSnapshot.Layout.COOKING;
			builder.recipe(new ViewerSnapshot.Recipe(category + "/" + RecipeOutputs.pathSegment(recipe.outputName()) + "/" + recipe.id(), category,
					0, 0, inputs,
					List.of(new ViewerSnapshot.Slot("", List.of(output), output.getCount(), ViewerSnapshot.Use.DEFAULT)),
					cooking ? recipe.cookingTime() : 0, cooking ? recipe.experience() : 0.0F, ""));
		}
	}

	private static ViewerSnapshot.Layout layout(VanillaStation station) {
		return switch (station) {
			case BLASTING, SMOKING -> ViewerSnapshot.Layout.COOKING;
			case SMITHING -> ViewerSnapshot.Layout.SMITHING;
			case STONECUTTER -> ViewerSnapshot.Layout.SINGLE;
			case BREWING -> ViewerSnapshot.Layout.BREWING;
			case ANVIL -> ViewerSnapshot.Layout.ANVIL;
			case GRINDSTONE -> ViewerSnapshot.Layout.GRINDSTONE;
			// [map, material] and [item, catalyst]: two inputs and a result, like the anvil row without a cost.
			case CARTOGRAPHY, ENCHANTING -> ViewerSnapshot.Layout.ANVIL;
			// [cloth, dye, pattern]: three inputs in a row, like smithing.
			case LOOM -> ViewerSnapshot.Layout.SMITHING;
		};
	}

	private static ViewerSnapshot.Use use(CraftingIngredientUse use) {
		return switch (use) {
			case DEFAULT -> ViewerSnapshot.Use.DEFAULT;
			case CONSUME -> ViewerSnapshot.Use.CONSUME;
			case KEEP -> ViewerSnapshot.Use.KEEP;
			case DAMAGE -> ViewerSnapshot.Use.DAMAGE;
		};
	}

	private static ViewerSnapshot.Use use(WorkstationRecipeRequest.IngredientUse use) {
		return switch (use) {
			case CONSUME -> ViewerSnapshot.Use.CONSUME;
			case KEEP -> ViewerSnapshot.Use.KEEP;
			case DAMAGE -> ViewerSnapshot.Use.DAMAGE;
		};
	}
}
