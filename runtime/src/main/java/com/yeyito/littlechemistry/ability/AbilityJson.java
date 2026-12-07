package com.yeyito.littlechemistry.ability;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The catalog encoding of {@link DynamicAbilitySpec} (definition key {@code abilities}, catalog format 30). */
public final class AbilityJson {
	private AbilityJson() {
	}

	public static JsonObject encode(DynamicAbilitySpec spec) {
		JsonObject encoded = new JsonObject();
		JsonArray meters = new JsonArray();
		for (DynamicMeter meter : spec.meters()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", meter.id());
			value.addProperty("label", meter.label());
			value.addProperty("min", meter.min());
			value.addProperty("max", meter.max());
			value.addProperty("initial", meter.initial());
			value.addProperty("regen", meter.regenPerSecond());
			value.addProperty("regenDelay", meter.regenDelayTicks());
			value.addProperty("resetOnDeath", meter.resetOnDeath());
			meters.add(value);
		}
		encoded.add("meters", meters);
		JsonArray abilities = new JsonArray();
		for (DynamicAbility ability : spec.abilities()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", ability.id());
			value.addProperty("name", ability.name());
			if (!ability.description().isEmpty()) value.addProperty("description", ability.description());
			value.addProperty("key", ability.key());
			value.addProperty("onUse", ability.onUse());
			value.addProperty("cooldown", ability.cooldownTicks());
			JsonObject costs = new JsonObject();
			ability.costs().forEach(costs::addProperty);
			value.add("costs", costs);
			value.addProperty("scope", ability.scope().serializedName());
			if (ability.icon() != null) value.add("icon", texture(ability.icon()));
			abilities.add(value);
		}
		encoded.add("abilities", abilities);
		JsonArray hud = new JsonArray();
		for (DynamicHudElement element : spec.hud()) {
			JsonObject value = new JsonObject();
			value.addProperty("kind", element.kind().serializedName());
			value.addProperty("bind", element.bind());
			value.addProperty("label", element.label());
			value.addProperty("anchor", element.anchor().serializedName());
			value.addProperty("x", element.x());
			value.addProperty("y", element.y());
			value.addProperty("width", element.width());
			value.addProperty("height", element.height());
			value.addProperty("color", hex(element.color()));
			value.addProperty("background", hex(element.background()));
			value.addProperty("border", hex(element.border()));
			if (!Double.isNaN(element.min())) value.addProperty("min", element.min());
			if (!Double.isNaN(element.max())) value.addProperty("max", element.max());
			value.addProperty("range", element.range());
			value.addProperty("segments", element.segments());
			value.addProperty("vertical", element.vertical());
			if (element.texture() != null) value.add("texture", texture(element.texture()));
			if (element.icon() != null) value.add("icon", texture(element.icon()));
			value.addProperty("when", element.when().serializedName());
			value.addProperty("hideAtRest", element.hideAtRest());
			hud.add(value);
		}
		encoded.add("hud", hud);
		return encoded;
	}

	public static DynamicAbilitySpec decode(JsonObject encoded) {
		List<DynamicMeter> meters = new ArrayList<>();
		for (JsonElement element : array(encoded, "meters")) {
			JsonObject value = element.getAsJsonObject();
			meters.add(new DynamicMeter(value.get("id").getAsString(), value.get("label").getAsString(),
					value.get("min").getAsDouble(), value.get("max").getAsDouble(), value.get("initial").getAsDouble(),
					value.get("regen").getAsDouble(), value.get("regenDelay").getAsInt(),
					value.get("resetOnDeath").getAsBoolean()));
		}
		List<DynamicAbility> abilities = new ArrayList<>();
		for (JsonElement element : array(encoded, "abilities")) {
			JsonObject value = element.getAsJsonObject();
			Map<String, Double> costs = new LinkedHashMap<>();
			if (value.has("costs")) {
				for (var cost : value.getAsJsonObject("costs").entrySet()) costs.put(cost.getKey(), cost.getValue().getAsDouble());
			}
			abilities.add(new DynamicAbility(value.get("id").getAsString(), value.get("name").getAsString(),
					value.has("description") ? value.get("description").getAsString() : "", value.get("key").getAsInt(),
					value.get("onUse").getAsBoolean(), value.get("cooldown").getAsInt(), costs,
					DynamicAbilityScope.parse(value.get("scope").getAsString()),
					value.has("icon") ? texture(value.getAsJsonObject("icon")) : null));
		}
		List<DynamicHudElement> hud = new ArrayList<>();
		for (JsonElement element : array(encoded, "hud")) {
			JsonObject value = element.getAsJsonObject();
			hud.add(new DynamicHudElement(DynamicHudKind.parse(value.get("kind").getAsString()),
					value.get("bind").getAsString(), value.get("label").getAsString(),
					DynamicHudAnchor.parse(value.get("anchor").getAsString()), value.get("x").getAsInt(),
					value.get("y").getAsInt(), value.get("width").getAsInt(), value.get("height").getAsInt(),
					argb(value.get("color").getAsString()), argb(value.get("background").getAsString()),
					argb(value.get("border").getAsString()),
					value.has("min") ? value.get("min").getAsDouble() : Double.NaN,
					value.has("max") ? value.get("max").getAsDouble() : Double.NaN,
					value.get("range").getAsDouble(), value.get("segments").getAsInt(),
					value.get("vertical").getAsBoolean(),
					value.has("texture") ? texture(value.getAsJsonObject("texture")) : null,
					value.has("icon") ? texture(value.getAsJsonObject("icon")) : null,
					DynamicAbilityScope.parse(value.get("when").getAsString()), value.get("hideAtRest").getAsBoolean()));
		}
		return new DynamicAbilitySpec(meters, abilities, hud);
	}

	private static JsonArray array(JsonObject encoded, String key) {
		return encoded.has(key) ? encoded.getAsJsonArray(key) : new JsonArray();
	}

	private static String hex(int argb) {
		return String.format(Locale.ROOT, "%08X", argb);
	}

	private static int argb(String hex) {
		return (int) Long.parseLong(hex, 16);
	}

	private static JsonObject texture(DynamicTextureSpec texture) {
		JsonObject encoded = new JsonObject();
		JsonArray palette = new JsonArray();
		texture.palette().forEach(palette::add);
		encoded.add("palette", palette);
		JsonArray rows = new JsonArray();
		texture.rows().forEach(rows::add);
		encoded.add("rows", rows);
		return encoded;
	}

	private static DynamicTextureSpec texture(JsonObject encoded) {
		List<String> palette = new ArrayList<>();
		encoded.getAsJsonArray("palette").forEach(value -> palette.add(value.getAsString()));
		List<String> rows = new ArrayList<>();
		encoded.getAsJsonArray("rows").forEach(value -> rows.add(value.getAsString()));
		return new DynamicTextureSpec(palette, rows);
	}
}
