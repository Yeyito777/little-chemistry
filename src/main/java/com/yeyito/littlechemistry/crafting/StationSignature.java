package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.ai.generation.RecipeVisualReferences;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One vanilla workstation plus the exact normalized stack (or emptiness) of each of its input slots. */
public final class StationSignature {
	private final VanillaStation station;
	private final List<ItemStack> inputs;
	private final int hashCode;

	public StationSignature(VanillaStation station, List<ItemStack> inputs) {
		if (inputs.size() != station.slots().size()) {
			throw new IllegalArgumentException(station.id() + " needs " + station.slots().size() + " input slots");
		}
		List<ItemStack> normalized = new ArrayList<>(inputs.size());
		for (ItemStack input : inputs) normalized.add(RecipeIngredient.normalize(input));
		this.station = station;
		this.inputs = List.copyOf(normalized);
		int hash = station.hashCode();
		for (ItemStack input : this.inputs) hash = hash * 31 + (input.isEmpty() ? 0 : ItemStack.hashItemAndComponents(input));
		this.hashCode = hash;
	}

	/** Null when fewer than the station's minimum number of inputs are present. */
	public static StationSignature of(VanillaStation station, List<ItemStack> inputs) {
		int present = 0;
		for (ItemStack input : inputs) if (!input.isEmpty()) present++;
		return present < station.minimumInputs() ? null : new StationSignature(station, inputs);
	}

	public VanillaStation station() {
		return station;
	}

	public List<ItemStack> inputs() {
		return inputs.stream().map(ItemStack::copy).toList();
	}

	String visualReferenceDigest() {
		return RecipeVisualReferences.digestForStacks(inputs);
	}

	boolean referencesDynamicContent(Set<String> names) {
		return inputs.stream().anyMatch(input -> RecipeIngredient.referencesDynamicContent(input, names));
	}

	boolean referencesUnavailableDynamicContent() {
		return inputs.stream().anyMatch(RecipeIngredient::referencesUnavailableDynamicContent);
	}

	public JsonObject toAiContext() {
		JsonObject context = new JsonObject();
		context.addProperty("recipeType", station.id());
		context.addProperty("process", "minecraft:" + station.id());
		// Same shape as generated workstations: the verifier enforces the primary output's capacity.
		JsonObject workstation = new JsonObject();
		workstation.addProperty("displayName", station.displayName());
		workstation.addProperty("processDescription", station.process());
		JsonObject primaryOutput = new JsonObject();
		primaryOutput.addProperty("id", "result");
		primaryOutput.addProperty("capacity", station.maximumOutput());
		workstation.add("primaryOutput", primaryOutput);
		context.add("workstation", workstation);
		context.addProperty("visualReferenceDigest", visualReferenceDigest());
		JsonArray ingredients = new JsonArray();
		Map<String, DynamicContentDefinition> dynamicIngredients = new LinkedHashMap<>();
		DynamicContentManager contentManager = DynamicContentManager.active();
		for (int index = 0; index < inputs.size(); index++) {
			JsonObject encoded = new JsonObject();
			encoded.addProperty("slot", station.slots().get(index));
			RecipeIngredient.describe(inputs.get(index), encoded, contentManager, dynamicIngredients);
			ingredients.add(encoded);
		}
		context.add("ingredients", ingredients);
		context.add("dynamicIngredients", RecipeIngredient.describeDynamicIngredients(dynamicIngredients));
		return context;
	}

	@Override
	public boolean equals(Object other) {
		if (this == other) return true;
		if (!(other instanceof StationSignature signature) || signature.station != station
				|| signature.hashCode != hashCode) return false;
		for (int index = 0; index < inputs.size(); index++) {
			if (!ItemStack.isSameItemSameComponents(inputs.get(index), signature.inputs.get(index))) return false;
		}
		return true;
	}

	@Override
	public int hashCode() {
		return hashCode;
	}
}
