package com.yeyito.littlechemistry.crafting;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.DynamicOps;
import com.yeyito.littlechemistry.behavior.WorkstationRecipeRequest;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * JSON for what a journaled recipe job holds (see {@code GenerationJob}): its recipe signature and the places it keeps
 * locked, in the same encodings as {@code ai-recipes.json} and {@code station-recipes.json}.
 */
final class RecipeJobCodec {
	private RecipeJobCodec() {
	}

	static JsonObject crafting(DynamicOps<JsonElement> ops, RecipeSignature signature) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("width", signature.width());
		encoded.addProperty("height", signature.height());
		encoded.addProperty("visualReferenceDigest", signature.visualReferenceDigest());
		encoded.add("ingredients", stacks(ops, signature.ingredients()));
		return encoded;
	}

	static RecipeSignature crafting(DynamicOps<JsonElement> ops, JsonObject encoded) {
		return new RecipeSignature(encoded.get("width").getAsInt(), encoded.get("height").getAsInt(),
				stacks(ops, encoded.getAsJsonArray("ingredients")), digest(encoded));
	}

	static JsonObject smelting(DynamicOps<JsonElement> ops, SmeltingRecipeSignature signature) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("visualReferenceDigest", signature.visualReferenceDigest());
		encoded.add("ingredient", stack(ops, signature.ingredient()));
		return encoded;
	}

	static SmeltingRecipeSignature smelting(DynamicOps<JsonElement> ops, JsonObject encoded) {
		return new SmeltingRecipeSignature(stack(ops, encoded.get("ingredient")), digest(encoded));
	}

	static JsonObject workstation(DynamicOps<JsonElement> ops, WorkstationRecipeSignature signature) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("workstation", signature.workstationName());
		encoded.addProperty("process", signature.processId());
		encoded.addProperty("discriminator", signature.discriminator());
		encoded.addProperty("visualReferenceDigest", signature.visualReferenceDigest());
		JsonArray ingredients = new JsonArray();
		for (WorkstationRecipeSignature.Ingredient ingredient : signature.ingredients()) {
			JsonObject value = new JsonObject();
			value.addProperty("slot", ingredient.slotId());
			value.add("stack", stack(ops, ingredient.stack()));
			value.addProperty("count", ingredient.count());
			value.addProperty("use", ingredient.use().name().toLowerCase(Locale.ROOT));
			ingredients.add(value);
		}
		encoded.add("ingredients", ingredients);
		return encoded;
	}

	static WorkstationRecipeSignature workstation(DynamicOps<JsonElement> ops, JsonObject encoded) {
		List<WorkstationRecipeSignature.Ingredient> ingredients = new ArrayList<>();
		for (JsonElement element : encoded.getAsJsonArray("ingredients")) {
			JsonObject value = element.getAsJsonObject();
			ingredients.add(new WorkstationRecipeSignature.Ingredient(value.get("slot").getAsString(),
					stack(ops, value.get("stack")), value.get("count").getAsInt(),
					WorkstationRecipeRequest.IngredientUse.valueOf(
							value.get("use").getAsString().toUpperCase(Locale.ROOT))));
		}
		return new WorkstationRecipeSignature(encoded.get("workstation").getAsString(),
				encoded.get("process").getAsString(),
				encoded.has("discriminator") ? encoded.get("discriminator").getAsString() : "", ingredients,
				digest(encoded));
	}

	static JsonObject station(DynamicOps<JsonElement> ops, StationSignature signature) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("station", signature.station().id());
		encoded.add("inputs", stacks(ops, signature.inputs()));
		return encoded;
	}

	static StationSignature station(DynamicOps<JsonElement> ops, JsonObject encoded) {
		return new StationSignature(VanillaStation.parse(encoded.get("station").getAsString()),
				stacks(ops, encoded.getAsJsonArray("inputs")));
	}

	/** A placed block: dimension and packed position. */
	static JsonObject place(ResourceKey<Level> dimension, long packedPos) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("dimension", dimension.identifier().toString());
		encoded.addProperty("pos", packedPos);
		return encoded;
	}

	static ResourceKey<Level> dimension(JsonObject place) {
		return ResourceKey.create(Registries.DIMENSION, Identifier.parse(place.get("dimension").getAsString()));
	}

	static long pos(JsonObject place) {
		return place.get("pos").getAsLong();
	}

	/** A crafting table on a stick, by the table id its carrier stacks keep. */
	static JsonObject portable(UUID tableId) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("portable", tableId.toString());
		return encoded;
	}

	private static JsonArray stacks(DynamicOps<JsonElement> ops, List<ItemStack> stacks) {
		JsonArray encoded = new JsonArray();
		for (ItemStack stack : stacks) encoded.add(stack(ops, stack));
		return encoded;
	}

	private static List<ItemStack> stacks(DynamicOps<JsonElement> ops, JsonArray encoded) {
		List<ItemStack> stacks = new ArrayList<>(encoded.size());
		for (JsonElement element : encoded) stacks.add(stack(ops, element));
		return stacks;
	}

	private static JsonElement stack(DynamicOps<JsonElement> ops, ItemStack stack) {
		return ItemStack.OPTIONAL_CODEC.encodeStart(ops, stack).getOrThrow(IllegalStateException::new);
	}

	private static ItemStack stack(DynamicOps<JsonElement> ops, JsonElement encoded) {
		return ItemStack.OPTIONAL_CODEC.parse(ops, encoded).getOrThrow(IllegalArgumentException::new);
	}

	private static String digest(JsonObject encoded) {
		return encoded.has("visualReferenceDigest") ? encoded.get("visualReferenceDigest").getAsString() : null;
	}
}
