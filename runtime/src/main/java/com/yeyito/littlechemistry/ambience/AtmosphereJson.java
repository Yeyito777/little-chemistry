package com.yeyito.littlechemistry.ambience;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Catalog JSON of {@link DynamicAtmosphere}; values equal to the defaults are omitted, missing keys decode to them. */
public final class AtmosphereJson {
	private AtmosphereJson() {
	}

	public static JsonObject encode(DynamicAtmosphere atmosphere) {
		JsonObject root = new JsonObject();
		if (!atmosphere.beds().isEmpty()) {
			JsonArray beds = new JsonArray();
			for (AmbienceLayer layer : atmosphere.beds()) {
				JsonObject value = new JsonObject();
				value.addProperty("id", layer.id());
				value.addProperty("sound", layer.sound());
				value.addProperty("gain", layer.gain());
				put(value, "pitch", layer.pitch(), 1);
				if (layer.emitters() != 0) value.addProperty("emitters", layer.emitters());
				put(value, "distance", layer.distance(), 8);
				put(value, "drift", layer.drift(), 0);
				put(value, "fade", layer.fade(), 3);
				if (!layer.when().always()) value.add("when", encode(layer.when()));
				if (layer.gainValue() != null) value.addProperty("gainValue", layer.gainValue());
				beds.add(value);
			}
			root.add("beds", beds);
		}
		if (!atmosphere.stingers().isEmpty()) {
			JsonArray stingers = new JsonArray();
			for (AmbienceStinger stinger : atmosphere.stingers()) {
				JsonObject value = new JsonObject();
				value.addProperty("id", stinger.id());
				value.add("sounds", strings(stinger.sounds()));
				value.addProperty("minVolume", stinger.minVolume());
				value.addProperty("maxVolume", stinger.maxVolume());
				value.addProperty("minPitch", stinger.minPitch());
				value.addProperty("maxPitch", stinger.maxPitch());
				value.addProperty("minInterval", stinger.minInterval());
				value.addProperty("maxInterval", stinger.maxInterval());
				put(value, "chance", stinger.chance(), 1);
				value.addProperty("placement", stinger.placement().name().toLowerCase(Locale.ROOT));
				value.addProperty("minDistance", stinger.minDistance());
				value.addProperty("maxDistance", stinger.maxDistance());
				if (!stinger.blocks().isEmpty()) value.add("blocks", strings(stinger.blocks()));
				if (stinger.blockRadius() != 8) value.addProperty("blockRadius", stinger.blockRadius());
				if (!stinger.when().always()) value.add("when", encode(stinger.when()));
				put(value, "cooldown", stinger.cooldown(), 0);
				if (stinger.noRepeat() != 0) value.addProperty("noRepeat", stinger.noRepeat());
				put(value, "duck", stinger.duck(), 0);
				put(value, "duckSeconds", stinger.duckSeconds(), 0);
				if (stinger.echoes() != 0) value.addProperty("echoes", stinger.echoes());
				put(value, "echoDelay", stinger.echoDelay(), 0.3F);
				put(value, "echoDecay", stinger.echoDecay(), 0.5F);
				stingers.add(value);
			}
			root.add("stingers", stingers);
		}
		AtmosphereLook look = atmosphere.look();
		AtmosphereLook base = AtmosphereLook.VANILLA;
		JsonObject lookJson = new JsonObject();
		put(lookJson, "fogColor", look.fogColor(), base.fogColor());
		put(lookJson, "fogStart", look.fogStart(), base.fogStart());
		put(lookJson, "fogEnd", look.fogEnd(), base.fogEnd());
		if (look.sky() != base.sky()) lookJson.addProperty("sky", look.sky().name().toLowerCase(Locale.ROOT));
		put(lookJson, "skyColor", look.skyColor(), base.skyColor());
		if (!look.clouds()) lookJson.addProperty("clouds", false);
		put(lookJson, "skyLight", look.skyLight(), base.skyLight());
		put(lookJson, "blockLight", look.blockLight(), base.blockLight());
		put(lookJson, "ambient", look.ambient(), base.ambient());
		put(lookJson, "crush", look.crush(), base.crush());
		put(lookJson, "gammaMin", look.gammaMin(), base.gammaMin());
		put(lookJson, "gammaMax", look.gammaMax(), base.gammaMax());
		put(lookJson, "tint", look.tint(), base.tint());
		put(lookJson, "vignette", look.vignette(), base.vignette());
		put(lookJson, "vignetteColor", look.vignetteColor(), base.vignetteColor());
		put(lookJson, "grain", look.grain(), base.grain());
		put(lookJson, "saturation", look.saturation(), base.saturation());
		put(lookJson, "contrast", look.contrast(), base.contrast());
		put(lookJson, "brightness", look.brightness(), base.brightness());
		put(lookJson, "fade", look.fade(), base.fade());
		if (!lookJson.isEmpty()) root.add("look", lookJson);
		if (atmosphere.music() != null) {
			AtmosphereMusic music = atmosphere.music();
			JsonObject value = new JsonObject();
			if (music.sound() != null) value.addProperty("sound", music.sound());
			value.addProperty("minDelay", music.minDelay());
			value.addProperty("maxDelay", music.maxDelay());
			value.addProperty("volume", music.volume());
			root.add("music", value);
		}
		if (!atmosphere.vanillaAmbience()) root.addProperty("vanillaAmbience", false);
		put(root, "volume", atmosphere.volume(), 1);
		if (!atmosphere.transitions().isEmpty()) {
			JsonArray transitions = new JsonArray();
			for (AtmosphereTransition transition : atmosphere.transitions()) {
				JsonObject value = new JsonObject();
				value.addProperty("id", transition.id());
				value.addProperty("color", transition.color());
				value.addProperty("hold", transition.hold());
				value.addProperty("fadeIn", transition.fadeIn());
				if (transition.sound() != null) value.addProperty("sound", transition.sound());
				value.addProperty("volume", transition.volume());
				value.addProperty("pitch", transition.pitch());
				if (transition.fx() != null) value.addProperty("fx", transition.fx());
				put(value, "bedDelay", transition.bedDelay(), 0);
				transitions.add(value);
			}
			root.add("transitions", transitions);
		}
		if (atmosphere.entry() != null) root.addProperty("entry", atmosphere.entry());
		if (atmosphere.exit() != null) root.addProperty("exit", atmosphere.exit());
		return root;
	}

	public static DynamicAtmosphere decode(JsonObject root) {
		List<AmbienceLayer> beds = new ArrayList<>();
		for (JsonObject value : objects(root, "beds")) {
			beds.add(new AmbienceLayer(str(value, "id", "bed"), str(value, "sound", ""), num(value, "gain", 1),
					num(value, "pitch", 1), (int) num(value, "emitters", 0), num(value, "distance", 8),
					num(value, "drift", 0), num(value, "fade", 3), condition(value), str(value, "gainValue", null)));
		}
		List<AmbienceStinger> stingers = new ArrayList<>();
		for (JsonObject value : objects(root, "stingers")) {
			stingers.add(new AmbienceStinger(str(value, "id", "stinger"), strings(value, "sounds"),
					num(value, "minVolume", 0.7F), num(value, "maxVolume", 1), num(value, "minPitch", 0.9F),
					num(value, "maxPitch", 1.1F), num(value, "minInterval", 30), num(value, "maxInterval", 90),
					num(value, "chance", 1),
					AmbienceStinger.Placement.valueOf(str(value, "placement", "around").toUpperCase(Locale.ROOT)),
					num(value, "minDistance", 16), num(value, "maxDistance", 48), strings(value, "blocks"),
					(int) num(value, "blockRadius", 8), condition(value), num(value, "cooldown", 0),
					(int) num(value, "noRepeat", 0), num(value, "duck", 0), num(value, "duckSeconds", 0),
					(int) num(value, "echoes", 0), num(value, "echoDelay", 0.3F), num(value, "echoDecay", 0.5F)));
		}
		AtmosphereLook base = AtmosphereLook.VANILLA;
		JsonObject lookJson = root.has("look") ? root.getAsJsonObject("look") : new JsonObject();
		AtmosphereLook look = new AtmosphereLook((int) lnum(lookJson, "fogColor", base.fogColor()),
				num(lookJson, "fogStart", base.fogStart()), num(lookJson, "fogEnd", base.fogEnd()),
				AtmosphereLook.Sky.valueOf(str(lookJson, "sky", "vanilla").toUpperCase(Locale.ROOT)),
				(int) lnum(lookJson, "skyColor", base.skyColor()),
				!lookJson.has("clouds") || lookJson.get("clouds").getAsBoolean(),
				num(lookJson, "skyLight", base.skyLight()), num(lookJson, "blockLight", base.blockLight()),
				num(lookJson, "ambient", base.ambient()), num(lookJson, "crush", base.crush()),
				num(lookJson, "gammaMin", base.gammaMin()), num(lookJson, "gammaMax", base.gammaMax()),
				(int) lnum(lookJson, "tint", base.tint()), num(lookJson, "vignette", base.vignette()),
				(int) lnum(lookJson, "vignetteColor", base.vignetteColor()), num(lookJson, "grain", base.grain()),
				num(lookJson, "saturation", base.saturation()), num(lookJson, "contrast", base.contrast()),
				num(lookJson, "brightness", base.brightness()), num(lookJson, "fade", base.fade()));
		AtmosphereMusic music = null;
		if (root.has("music")) {
			JsonObject value = root.getAsJsonObject("music");
			music = new AtmosphereMusic(str(value, "sound", null), num(value, "minDelay", 30), num(value, "maxDelay", 120),
					num(value, "volume", 1));
		}
		List<AtmosphereTransition> transitions = new ArrayList<>();
		for (JsonObject value : objects(root, "transitions")) {
			transitions.add(new AtmosphereTransition(str(value, "id", "arrive"), (int) lnum(value, "color", 0),
					num(value, "hold", 0), num(value, "fadeIn", 1), str(value, "sound", null), num(value, "volume", 1),
					num(value, "pitch", 1), str(value, "fx", null), num(value, "bedDelay", 0)));
		}
		return new DynamicAtmosphere(beds, stingers, look, music,
				!root.has("vanillaAmbience") || root.get("vanillaAmbience").getAsBoolean(), num(root, "volume", 1),
				transitions, str(root, "entry", null), str(root, "exit", null));
	}

	static JsonObject encode(AmbienceCondition condition) {
		AmbienceCondition base = AmbienceCondition.ALWAYS;
		JsonObject value = new JsonObject();
		put(value, "minLight", condition.minLight(), base.minLight());
		put(value, "maxLight", condition.maxLight(), base.maxLight());
		put(value, "minY", condition.minY(), base.minY());
		put(value, "maxY", condition.maxY(), base.maxY());
		put(value, "alone", condition.alone(), base.alone());
		if (condition.motion() != base.motion()) value.addProperty("motion", condition.motion().name().toLowerCase(Locale.ROOT));
		put(value, "stillSeconds", condition.stillSeconds(), base.stillSeconds());
		put(value, "minSeconds", condition.minSeconds(), base.minSeconds());
		put(value, "maxSeconds", condition.maxSeconds(), base.maxSeconds());
		if (!condition.biomes().isEmpty()) value.add("biomes", strings(condition.biomes()));
		if (!condition.near().isEmpty()) {
			value.add("near", strings(condition.near()));
			value.addProperty("nearRadius", condition.nearRadius());
		}
		if (condition.sky() != base.sky()) value.addProperty("sky", condition.sky().name().toLowerCase(Locale.ROOT));
		put(value, "fromTime", condition.fromTime(), base.fromTime());
		put(value, "toTime", condition.toTime(), base.toTime());
		if (condition.value() != null) {
			value.addProperty("value", condition.value());
			value.addProperty("valueMin", condition.valueMin());
			value.addProperty("valueMax", condition.valueMax());
		}
		return value;
	}

	private static AmbienceCondition condition(JsonObject parent) {
		if (!parent.has("when")) return AmbienceCondition.ALWAYS;
		JsonObject value = parent.getAsJsonObject("when");
		AmbienceCondition base = AmbienceCondition.ALWAYS;
		return new AmbienceCondition((int) num(value, "minLight", base.minLight()), (int) num(value, "maxLight", base.maxLight()),
				(int) num(value, "minY", base.minY()), (int) num(value, "maxY", base.maxY()), num(value, "alone", 0),
				AmbienceCondition.Motion.valueOf(str(value, "motion", "any").toUpperCase(Locale.ROOT)),
				num(value, "stillSeconds", 0), num(value, "minSeconds", 0), num(value, "maxSeconds", 0),
				strings(value, "biomes"), strings(value, "near"), (int) num(value, "nearRadius", 0),
				AmbienceCondition.Sky.valueOf(str(value, "sky", "any").toUpperCase(Locale.ROOT)),
				(int) num(value, "fromTime", -1), (int) num(value, "toTime", -1), str(value, "value", null),
				num(value, "valueMin", 0), num(value, "valueMax", 0));
	}

	private static void put(JsonObject object, String key, float value, float base) {
		if (value != base) object.addProperty(key, value);
	}

	private static void put(JsonObject object, String key, int value, int base) {
		if (value != base) object.addProperty(key, value);
	}

	private static float num(JsonObject object, String key, float fallback) {
		return object.has(key) ? object.get(key).getAsFloat() : fallback;
	}

	private static long lnum(JsonObject object, String key, long fallback) {
		return object.has(key) ? object.get(key).getAsLong() : fallback;
	}

	private static String str(JsonObject object, String key, String fallback) {
		return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : fallback;
	}

	private static List<JsonObject> objects(JsonObject object, String key) {
		List<JsonObject> result = new ArrayList<>();
		if (object.has(key)) for (JsonElement element : object.getAsJsonArray(key)) result.add(element.getAsJsonObject());
		return result;
	}

	private static List<String> strings(JsonObject object, String key) {
		List<String> result = new ArrayList<>();
		if (object.has(key)) for (JsonElement element : object.getAsJsonArray(key)) result.add(element.getAsString());
		return result;
	}

	private static JsonArray strings(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}
}
