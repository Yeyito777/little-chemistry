package com.yeyito.littlechemistry.npc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/** Catalog JSON for {@link DynamicNpcSpec} (definition field {@code npc}, catalog format 30). */
public final class DynamicNpcJson {
	private DynamicNpcJson() {
	}

	public static JsonObject encode(DynamicNpcSpec spec) {
		JsonObject json = new JsonObject();
		json.addProperty("name", spec.name());
		json.addProperty("role", spec.role());
		json.addProperty("greeting", spec.greeting());
		if (!spec.returningGreeting().isEmpty()) {
			json.addProperty("returningGreeting", spec.returningGreeting());
		}
		if (!spec.personality().isEmpty()) json.addProperty("personality", spec.personality());
		if (!spec.speakingStyle().isEmpty()) json.addProperty("speakingStyle", spec.speakingStyle());
		if (!spec.knowledge().isEmpty()) json.addProperty("knowledge", spec.knowledge());
		if (!spec.goals().isEmpty()) json.addProperty("goals", spec.goals());
		if (spec.worldKnowledge()) json.addProperty("worldKnowledge", true);
		if (spec.follow()) json.addProperty("follow", true);
		if (!spec.trades().isEmpty()) {
			JsonArray trades = new JsonArray();
			for (DynamicNpcTrade trade : spec.trades()) {
				JsonObject entry = new JsonObject();
				entry.addProperty("id", trade.id());
				entry.add("wants", stacks(trade.wants()));
				entry.add("gives", stacks(trade.gives()));
				if (trade.perPlayer() > 0) entry.addProperty("perPlayer", trade.perPlayer());
				trades.add(entry);
			}
			json.add("trades", trades);
		}
		if (!spec.gifts().isEmpty()) {
			JsonArray gifts = new JsonArray();
			for (DynamicNpcGift gift : spec.gifts()) {
				JsonObject entry = new JsonObject();
				entry.addProperty("item", gift.item());
				entry.addProperty("maxPerGift", gift.maxPerGift());
				entry.addProperty("perPlayerPerDay", gift.perPlayerPerDay());
				gifts.add(entry);
			}
			json.add("gifts", gifts);
		}
		return json;
	}

	public static DynamicNpcSpec decode(JsonObject json) {
		List<DynamicNpcTrade> trades = new ArrayList<>();
		if (json.get("trades") instanceof JsonArray array) {
			for (JsonElement element : array) {
				JsonObject entry = element.getAsJsonObject();
				trades.add(new DynamicNpcTrade(string(entry, "id"), stacks(entry.getAsJsonArray("wants")),
						stacks(entry.getAsJsonArray("gives")), integer(entry, "perPlayer", 0)));
			}
		}
		List<DynamicNpcGift> gifts = new ArrayList<>();
		if (json.get("gifts") instanceof JsonArray array) {
			for (JsonElement element : array) {
				JsonObject entry = element.getAsJsonObject();
				gifts.add(new DynamicNpcGift(string(entry, "item"), integer(entry, "maxPerGift", 1),
						integer(entry, "perPlayerPerDay", 1)));
			}
		}
		return new DynamicNpcSpec(string(json, "name"), string(json, "role"), string(json, "greeting"),
				string(json, "returningGreeting"), string(json, "personality"), string(json, "speakingStyle"),
				string(json, "knowledge"), string(json, "goals"), bool(json, "worldKnowledge"), bool(json, "follow"), trades, gifts);
	}

	private static JsonArray stacks(List<DynamicNpcStack> stacks) {
		JsonArray array = new JsonArray();
		for (DynamicNpcStack stack : stacks) {
			JsonObject entry = new JsonObject();
			entry.addProperty("item", stack.item());
			entry.addProperty("count", stack.count());
			array.add(entry);
		}
		return array;
	}

	private static List<DynamicNpcStack> stacks(JsonArray array) {
		List<DynamicNpcStack> stacks = new ArrayList<>();
		if (array == null) return stacks;
		for (JsonElement element : array) {
			JsonObject entry = element.getAsJsonObject();
			stacks.add(new DynamicNpcStack(string(entry, "item"), integer(entry, "count", 1)));
		}
		return stacks;
	}

	private static String string(JsonObject json, String key) {
		JsonElement value = json.get(key);
		return value == null || value.isJsonNull() ? "" : value.getAsString();
	}

	private static int integer(JsonObject json, String key, int fallback) {
		JsonElement value = json.get(key);
		return value == null || value.isJsonNull() ? fallback : value.getAsInt();
	}

	private static boolean bool(JsonObject json, String key) {
		JsonElement value = json.get(key);
		return value != null && !value.isJsonNull() && value.getAsBoolean();
	}
}
