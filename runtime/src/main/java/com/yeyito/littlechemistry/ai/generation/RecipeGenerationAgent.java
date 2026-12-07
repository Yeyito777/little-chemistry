package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.crafting.CraftingIngredientUse;
import com.yeyito.littlechemistry.crafting.RecipeAlternates;
import com.yeyito.littlechemistry.crafting.WorkstationRecipeRejection;

import java.io.IOException;
import java.util.List;

/** Generates recipe choice, process data, content source, visuals, and behavior in one generalist workspace pass. */
public final class RecipeGenerationAgent {
	public RecipeGenerationAgent() {
	}

	public GeneratedRecipe generate(JsonObject recipeContext) throws IOException, InterruptedException {
		return generate(recipeContext, null, null);
	}

	/** Generates a complete recipe governed by an optional AI-authored workstation policy and closed data schema. */
	public GeneratedRecipe generate(JsonObject recipeContext, String workstationPolicy, JsonObject recipeDataSchema)
			throws IOException, InterruptedException {
		return generate(recipeContext, workstationPolicy, recipeDataSchema, null);
	}

	/** Generates a complete recipe; the Exocortex conversation itself is the log (apps/little-chemistry/). */
	public GeneratedRecipe generate(JsonObject recipeContext, String workstationPolicy, JsonObject recipeDataSchema,
			Object unusedExporter) throws IOException, InterruptedException {
		return generate(recipeContext, workstationPolicy, recipeDataSchema,
				(java.util.function.Consumer<String>) null);
	}

	/** As above; {@code notice} hears plain-language progress meant for the requesting players. */
	public GeneratedRecipe generate(JsonObject recipeContext, String workstationPolicy, JsonObject recipeDataSchema,
			java.util.function.Consumer<String> notice) throws IOException, InterruptedException {
		return generate(recipeContext, workstationPolicy, recipeDataSchema, notice, null);
	}

	/** As above, journaled as {@code job} so a server restart carries it on (null: not journaled). */
	public GeneratedRecipe generate(JsonObject recipeContext, String workstationPolicy, JsonObject recipeDataSchema,
			java.util.function.Consumer<String> notice, GenerationJob job) throws IOException, InterruptedException {
		if (recipeContext == null) throw new IllegalArgumentException("Recipe context is required");
		if ((workstationPolicy == null) != (recipeDataSchema == null)) {
			throw new IllegalArgumentException("Workstation policy and recipe-data schema must be supplied together");
		}
		try {
			WorkspaceGenerationVerifier.VerifiedGeneration generated = new ContentGenerationAgent(notice)
					.generateRecipe(recipeContext, workstationPolicy, recipeDataSchema, job);
			return new GeneratedRecipe(generated.type(), generated.armorSlot(), generated.displayName(),
					generated.outputCount(), generated.ingredientUses(), generated.recipeData(), generated.content(), null,
					null, generated.alternates());
		} catch (RecipeRejectedException rejected) {
			return GeneratedRecipe.rejected(rejected.rejection());
		} catch (ExistingResultChosenException existing) {
			return GeneratedRecipe.existing(existing.result());
		}
	}

	/**
	 * One finished recipe job: new content ({@code content}), a workstation rejection, or an existing item to give
	 * ({@code existingOutput}, a stored recipe output; no content is created).
	 */
	public record GeneratedRecipe(DynamicContentType type, DynamicArmorSlot armorSlot, String displayName,
			int outputCount, List<CraftingIngredientUse> ingredientUses, JsonObject recipeData, GeneratedContentSpec content,
			WorkstationRecipeRejection rejection, String existingOutput, RecipeAlternates alternates) {
		public GeneratedRecipe(DynamicContentType type, DynamicArmorSlot armorSlot, String displayName,
				int outputCount, List<CraftingIngredientUse> ingredientUses, JsonObject recipeData,
				GeneratedContentSpec content, WorkstationRecipeRejection rejection, String existingOutput) {
			this(type, armorSlot, displayName, outputCount, ingredientUses, recipeData, content, rejection,
					existingOutput, RecipeAlternates.NONE);
		}

		public GeneratedRecipe(DynamicContentType type, DynamicArmorSlot armorSlot, String displayName,
				int outputCount, List<CraftingIngredientUse> ingredientUses, JsonObject recipeData,
				GeneratedContentSpec content, WorkstationRecipeRejection rejection) {
			this(type, armorSlot, displayName, outputCount, ingredientUses, recipeData, content, rejection, null);
		}

		public GeneratedRecipe(DynamicContentType type, DynamicArmorSlot armorSlot, String displayName,
				int outputCount, JsonObject recipeData, GeneratedContentSpec content) {
			this(type, armorSlot, displayName, outputCount, List.of(), recipeData, content, null);
		}

		public GeneratedRecipe(DynamicContentType type, DynamicArmorSlot armorSlot, String displayName,
				int outputCount, List<CraftingIngredientUse> ingredientUses, JsonObject recipeData,
				GeneratedContentSpec content) {
			this(type, armorSlot, displayName, outputCount, ingredientUses, recipeData, content, null);
		}

		public GeneratedRecipe {
			alternates = alternates == null ? RecipeAlternates.NONE : alternates;
			ingredientUses = ingredientUses == null ? List.of() : List.copyOf(ingredientUses);
			recipeData = recipeData == null ? new JsonObject() : recipeData.deepCopy();
			if (existingOutput != null) {
				if (type != null || armorSlot != null || displayName != null || content != null || rejection != null
						|| outputCount < 1 || outputCount > 64) {
					throw new IllegalArgumentException("An existing-item recipe cannot also contain generated content");
				}
			} else if (rejection == null) {
				if (type == null || displayName == null || content == null || outputCount < 1) {
					throw new IllegalArgumentException("Successful generated recipe is incomplete");
				}
			} else if (type != null || armorSlot != null || displayName != null || content != null || outputCount != 0
					|| !ingredientUses.isEmpty() || !recipeData.isEmpty()) {
				throw new IllegalArgumentException("Rejected recipe cannot also contain generated content");
			}
		}

		static GeneratedRecipe rejected(WorkstationRecipeRejection rejection) {
			return new GeneratedRecipe(null, null, null, 0, List.of(), new JsonObject(), null, rejection);
		}

		static GeneratedRecipe existing(ExistingResult result) {
			return new GeneratedRecipe(null, null, null, result.outputCount(), result.ingredientUses(),
					result.recipeData(), null, null, result.output(), result.alternates());
		}

		public boolean isRejected() {
			return rejection != null;
		}

		/** Whether this recipe gives an existing item ({@link #existingOutput}) instead of new content. */
		public boolean isExisting() {
			return existingOutput != null;
		}

		@Override
		public JsonObject recipeData() {
			return recipeData.deepCopy();
		}
	}
}
