package com.yeyito.littlechemistry.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** Catalog (format 30+) encoding of a generated enchantment. */
public final class DynamicEnchantmentJson {
	private DynamicEnchantmentJson() {
	}

	public static JsonObject encode(DynamicEnchantmentSpec spec) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("slot", spec.slot());
		encoded.addProperty("name", spec.name());
		encoded.addProperty("maxLevel", spec.maxLevel());
		encoded.add("supportedItems", strings(spec.supportedItems()));
		encoded.add("primaryItems", strings(spec.primaryItems()));
		encoded.addProperty("weight", spec.weight());
		encoded.addProperty("minCostBase", spec.minCostBase());
		encoded.addProperty("minCostPerLevel", spec.minCostPerLevel());
		encoded.addProperty("maxCostBase", spec.maxCostBase());
		encoded.addProperty("maxCostPerLevel", spec.maxCostPerLevel());
		encoded.addProperty("anvilCost", spec.anvilCost());
		encoded.add("slots", strings(spec.slots()));
		encoded.addProperty("treasure", spec.treasure());
		encoded.addProperty("curse", spec.curse());
		encoded.addProperty("enchantingTable", spec.enchantingTable());
		encoded.addProperty("tradeable", spec.tradeable());
		encoded.addProperty("randomLoot", spec.randomLoot());
		encoded.add("exclusiveWith", strings(spec.exclusiveWith()));
		encoded.add("tags", strings(spec.tags()));
		encoded.addProperty("effects", spec.effects());
		encoded.addProperty("bookLevel", spec.bookLevel());
		return encoded;
	}

	public static DynamicEnchantmentSpec decode(JsonObject encoded) {
		return new DynamicEnchantmentSpec(
				encoded.get("slot").getAsInt(),
				encoded.get("name").getAsString(),
				encoded.get("maxLevel").getAsInt(),
				strings(encoded.getAsJsonArray("supportedItems")),
				strings(encoded.getAsJsonArray("primaryItems")),
				encoded.get("weight").getAsInt(),
				encoded.get("minCostBase").getAsInt(),
				encoded.get("minCostPerLevel").getAsInt(),
				encoded.get("maxCostBase").getAsInt(),
				encoded.get("maxCostPerLevel").getAsInt(),
				encoded.get("anvilCost").getAsInt(),
				strings(encoded.getAsJsonArray("slots")),
				encoded.get("treasure").getAsBoolean(),
				encoded.get("curse").getAsBoolean(),
				encoded.get("enchantingTable").getAsBoolean(),
				encoded.get("tradeable").getAsBoolean(),
				encoded.get("randomLoot").getAsBoolean(),
				strings(encoded.getAsJsonArray("exclusiveWith")),
				strings(encoded.getAsJsonArray("tags")),
				encoded.get("effects").getAsString(),
				encoded.get("bookLevel").getAsInt());
	}

	private static JsonArray strings(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}

	private static List<String> strings(JsonArray array) {
		List<String> values = new ArrayList<>();
		if (array != null) for (JsonElement element : array) values.add(element.getAsString());
		return values;
	}
}
