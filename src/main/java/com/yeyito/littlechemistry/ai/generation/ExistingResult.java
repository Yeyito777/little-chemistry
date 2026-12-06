package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.crafting.CraftingIngredientUse;
import com.yeyito.littlechemistry.crafting.RecipeAlternates;
import com.yeyito.littlechemistry.crafting.RecipeOutputs;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * A recipe result that reuses something that already exists (a vanilla or mod item, or this world's generated content)
 * instead of inventing new content: {@code {"kind":"existing","id":"minecraft:bone_meal","outputCount":2}} in
 * {@code result.json}. It is terminal like a workstation rejection: no source is written or compiled.
 *
 * @param output the stored recipe output: a generated content name or a full registry id ({@link RecipeOutputs})
 */
public record ExistingResult(String output, int outputCount, List<CraftingIngredientUse> ingredientUses,
		JsonObject recipeData, RecipeAlternates alternates) {
	public static final String KIND = "existing";

	public ExistingResult(String output, int outputCount, List<CraftingIngredientUse> ingredientUses,
			JsonObject recipeData) {
		this(output, outputCount, ingredientUses, recipeData, RecipeAlternates.NONE);
	}

	public ExistingResult {
		alternates = alternates == null ? RecipeAlternates.NONE : alternates;
		if (!RecipeOutputs.isValidStoredOutput(output)) throw new IllegalArgumentException("Invalid existing output");
		if (outputCount < 1 || outputCount > 64) throw new IllegalArgumentException("outputCount must be 1-64");
		ingredientUses = ingredientUses == null ? List.of() : List.copyOf(ingredientUses);
		recipeData = recipeData == null ? new JsonObject() : recipeData.deepCopy();
	}

	@Override
	public JsonObject recipeData() {
		return recipeData.deepCopy();
	}

	static boolean isExisting(JsonObject result) {
		return result != null && result.get("kind") instanceof com.google.gson.JsonPrimitive kind && kind.isString()
				&& KIND.equals(kind.getAsString());
	}

	/** What one craft of the recipe in {@code context} consumes, by ingredient identity, and every identity it uses. */
	record Tally(Map<String, Integer> consumed, Set<String> present) {
	}

	/**
	 * Reads the ingredient identities and consumed counts from a recipe context (crafting grid, furnace ingredient,
	 * vanilla station inputs, or captured workstation ingredients). Crafting slots whose use is keep or damage are
	 * used but not consumed.
	 */
	static Tally tally(JsonObject context, List<CraftingIngredientUse> craftingUses) {
		Map<String, Integer> consumed = new HashMap<>();
		Set<String> present = new HashSet<>();
		if (context == null) return new Tally(consumed, present);
		if (context.get("grid") instanceof JsonArray grid) {
			for (int slot = 0; slot < grid.size(); slot++) {
				if (!(grid.get(slot) instanceof JsonObject cell) || cell.has("empty")) continue;
				String identity = identity(cell);
				if (identity == null) continue;
				present.add(identity);
				CraftingIngredientUse use = slot < craftingUses.size() ? craftingUses.get(slot) : CraftingIngredientUse.DEFAULT;
				if (use == CraftingIngredientUse.DEFAULT) {
					String defaultUse = cell.has("defaultIngredientUse") ? cell.get("defaultIngredientUse").getAsString() : "";
					use = switch (defaultUse) {
						case "keep" -> CraftingIngredientUse.KEEP;
						case "damage" -> CraftingIngredientUse.DAMAGE;
						default -> CraftingIngredientUse.CONSUME;
					};
				}
				if (use == CraftingIngredientUse.CONSUME) consumed.merge(identity, 1, Integer::sum);
			}
		}
		if (context.get("ingredient") instanceof JsonObject ingredient) {
			String identity = identity(ingredient);
			if (identity != null) {
				present.add(identity);
				consumed.merge(identity, 1, Integer::sum);
			}
		}
		if (context.get("ingredients") instanceof JsonArray ingredients) {
			for (JsonElement element : ingredients) {
				if (!(element instanceof JsonObject ingredient) || ingredient.has("empty")) continue;
				String identity = identity(ingredient);
				if (identity == null) continue;
				present.add(identity);
				int count = ingredient.has("requiredCount") ? ingredient.get("requiredCount").getAsInt() : 1;
				String use = ingredient.has("use") ? ingredient.get("use").getAsString() : "consume";
				if (use.equals("consume")) consumed.merge(identity, count, Integer::sum);
			}
		}
		return new Tally(consumed, present);
	}

	private static String identity(JsonObject ingredient) {
		if (ingredient.has("dynamicContentId")) return ingredient.get("dynamicContentId").getAsString();
		return ingredient.has("itemId") ? ingredient.get("itemId").getAsString() : null;
	}

	/** Resolves and checks an existing result's id and count against a recipe context; throws with a model-facing reason. */
	static String checkedOutput(String requestedId, int outputCount, JsonObject context,
			List<CraftingIngredientUse> craftingUses, Function<String, DynamicContentDefinition> generated) {
		String output = RecipeOutputs.resolveExisting(requestedId, generated);
		Tally tally = tally(context, craftingUses);
		String duplication = RecipeOutputs.duplicationProblem(output, outputCount, tally.consumed(), tally.present());
		if (duplication != null) throw new IllegalArgumentException(duplication);
		var prototype = RecipeOutputs.prototype(output);
		if (!prototype.isEmpty() && outputCount > prototype.getMaxStackSize()) {
			throw new IllegalArgumentException("`" + RecipeOutputs.identity(output) + "` stacks to "
					+ prototype.getMaxStackSize() + ", so outputCount must be at most " + prototype.getMaxStackSize());
		}
		return output;
	}
}
