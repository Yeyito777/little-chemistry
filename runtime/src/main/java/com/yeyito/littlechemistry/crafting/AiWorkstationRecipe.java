package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonObject;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

/** One persistent generated result or rejection and process-data payload for an AI-defined workstation signature. */
public final class AiWorkstationRecipe {
	private final WorkstationRecipeSignature signature;
	private final String outputName;
	private final int outputCount;
	private final JsonObject recipeData;
	private final WorkstationRecipeRejection rejection;
	private final boolean alternate;

	public AiWorkstationRecipe(WorkstationRecipeSignature signature, String outputName, int outputCount,
			JsonObject recipeData) {
		this(signature, outputName, outputCount, recipeData, false);
	}

	/**
	 * @param alternate an alternate input set the AI declared for another recipe's result: it matches placed inputs by
	 *                  slot, item and count alone, since the station's own discriminator describes the original inputs
	 */
	public AiWorkstationRecipe(WorkstationRecipeSignature signature, String outputName, int outputCount,
			JsonObject recipeData, boolean alternate) {
		if (signature == null) throw new IllegalArgumentException("Workstation recipe signature is required");
		if (!RecipeOutputs.isValidStoredOutput(outputName)) {
			throw new IllegalArgumentException("Invalid workstation output name");
		}
		if (outputCount < 1 || outputCount > 64) {
			throw new IllegalArgumentException("Workstation output count must be between 1 and 64");
		}
		this.signature = signature;
		this.outputName = outputName;
		this.outputCount = outputCount;
		this.recipeData = recipeData == null ? new JsonObject() : recipeData.deepCopy();
		this.rejection = null;
		this.alternate = alternate;
	}

	private AiWorkstationRecipe(WorkstationRecipeSignature signature, WorkstationRecipeRejection rejection) {
		if (signature == null) throw new IllegalArgumentException("Workstation recipe signature is required");
		if (rejection == null) throw new IllegalArgumentException("Workstation recipe rejection is required");
		this.signature = signature;
		this.outputName = null;
		this.outputCount = 1;
		this.recipeData = new JsonObject();
		this.rejection = rejection;
		this.alternate = false;
	}

	public static AiWorkstationRecipe rejected(WorkstationRecipeSignature signature,
			WorkstationRecipeRejection rejection) {
		return new AiWorkstationRecipe(signature, rejection);
	}

	public WorkstationRecipeSignature signature() {
		return signature;
	}

	public String outputName() {
		return outputName;
	}

	public int outputCount() {
		return outputCount;
	}

	public JsonObject recipeData() {
		return recipeData.deepCopy();
	}

	public boolean isAlternate() {
		return alternate;
	}

	public boolean isRejected() {
		return rejection != null;
	}

	public WorkstationRecipeRejection rejection() {
		return rejection;
	}

	public boolean referencesOutput(Set<String> outputNames) {
		return outputName != null && outputNames.contains(outputName);
	}

	public boolean outputAvailable() {
		return isRejected() || RecipeOutputs.available(outputName);
	}

	public ItemStack outputStack() {
		if (rejection != null) return rejection.displayStack();
		return RecipeOutputs.stack(outputName, outputCount);
	}
}
