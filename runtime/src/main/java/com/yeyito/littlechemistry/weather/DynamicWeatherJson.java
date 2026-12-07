package com.yeyito.littlechemistry.weather;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.worldgen.DynamicBiomeFilter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The catalog form of {@link DynamicWeatherSpec} (inside each definition's {@code weather} entry). */
public final class DynamicWeatherJson {
	private DynamicWeatherJson() {
	}

	public static JsonObject encode(DynamicWeatherSpec spec) {
		JsonObject root = new JsonObject();
		JsonArray events = new JsonArray();
		for (DynamicWeatherEvent event : spec.events()) events.add(encodeEvent(event));
		root.add("events", events);
		root.add("sky", encodeObjects(spec.sky()));
		root.add("skyDimensions", strings(spec.skyDimensions()));
		return root;
	}

	public static DynamicWeatherSpec decode(JsonObject root) {
		List<DynamicWeatherEvent> events = new ArrayList<>();
		for (JsonElement element : array(root, "events")) events.add(decodeEvent(element.getAsJsonObject()));
		return new DynamicWeatherSpec(events, decodeObjects(array(root, "sky")), stringList(root, "skyDimensions"));
	}

	private static JsonObject encodeEvent(DynamicWeatherEvent event) {
		JsonObject value = new JsonObject();
		value.addProperty("id", event.id());
		value.addProperty("displayName", event.displayName());
		JsonObject where = new JsonObject();
		where.add("dimensions", strings(event.where().dimensions()));
		where.add("biomes", strings(event.where().biomes()));
		where.add("excluded", strings(event.where().excluded()));
		value.add("where", where);
		value.addProperty("minSeconds", event.minSeconds());
		value.addProperty("maxSeconds", event.maxSeconds());
		value.addProperty("fadeSeconds", event.fadeSeconds());
		value.addProperty("chancePerDay", event.chancePerDay());
		value.addProperty("time", event.time().name());
		value.addProperty("requires", event.requires().name());
		value.addProperty("vanilla", event.vanilla().name());
		if (event.precipitation() != null) value.add("precipitation", encodePrecipitation(event.precipitation()));
		if (event.sky() != null) value.add("sky", encodeTint(event.sky()));
		value.add("skyObjects", encodeObjects(event.skyObjects()));
		if (event.loopSound() != null) value.addProperty("loopSound", event.loopSound());
		value.addProperty("loopVolume", event.loopVolume());
		if (event.randomSound() != null) value.addProperty("randomSound", event.randomSound());
		value.addProperty("randomSoundSeconds", event.randomSoundSeconds());
		value.addProperty("randomSoundVolume", event.randomSoundVolume());
		value.addProperty("tickInterval", event.tickInterval());
		value.addProperty("announce", event.announce());
		return value;
	}

	private static DynamicWeatherEvent decodeEvent(JsonObject value) {
		JsonObject where = value.has("where") ? value.getAsJsonObject("where") : null;
		DynamicBiomeFilter filter = where == null ? DynamicBiomeFilter.overworld()
				: new DynamicBiomeFilter(stringList(where, "dimensions"), stringList(where, "biomes"),
						stringList(where, "excluded"));
		return new DynamicWeatherEvent(
				string(value, "id", ""),
				string(value, "displayName", ""),
				filter,
				integer(value, "minSeconds", 60),
				integer(value, "maxSeconds", 300),
				number(value, "fadeSeconds", 6),
				number(value, "chancePerDay", 0),
				enumValue(DynamicWeatherEvent.Time.class, string(value, "time", "ANY")),
				enumValue(DynamicWeatherEvent.Condition.class, string(value, "requires", "ANY")),
				enumValue(DynamicWeatherEvent.Vanilla.class, string(value, "vanilla", "KEEP")),
				value.has("precipitation") ? decodePrecipitation(value.getAsJsonObject("precipitation")) : null,
				value.has("sky") ? decodeTint(value.getAsJsonObject("sky")) : null,
				decodeObjects(array(value, "skyObjects")),
				string(value, "loopSound", null),
				number(value, "loopVolume", 1),
				string(value, "randomSound", null),
				number(value, "randomSoundSeconds", 20),
				number(value, "randomSoundVolume", 1),
				integer(value, "tickInterval", 20),
				!value.has("announce") || value.get("announce").getAsBoolean());
	}

	private static JsonObject encodePrecipitation(DynamicPrecipitation p) {
		JsonObject value = new JsonObject();
		value.addProperty("style", p.style().name());
		if (p.texture() != null) {
			JsonObject texture = new JsonObject();
			texture.add("palette", strings(p.texture().palette()));
			texture.add("rows", strings(p.texture().rows()));
			value.add("texture", texture);
		}
		value.addProperty("color", p.color());
		value.addProperty("opacity", p.opacity());
		value.addProperty("density", p.density());
		value.addProperty("speed", p.speed());
		value.addProperty("wind", p.wind());
		value.addProperty("width", p.width());
		value.addProperty("glow", p.glow());
		if (p.particle() != null) value.addProperty("particle", p.particle());
		value.addProperty("particlesPerTick", p.particlesPerTick());
		value.addProperty("particleFall", p.particleFall());
		if (p.ground() != null) value.addProperty("ground", p.ground());
		value.addProperty("groundPerTick", p.groundPerTick());
		value.addProperty("replaceVanilla", p.replaceVanilla());
		return value;
	}

	private static DynamicPrecipitation decodePrecipitation(JsonObject value) {
		DynamicTextureSpec texture = null;
		if (value.has("texture")) {
			JsonObject encoded = value.getAsJsonObject("texture");
			texture = new DynamicTextureSpec(stringList(encoded, "palette"), stringList(encoded, "rows"));
		}
		return new DynamicPrecipitation(
				enumValue(DynamicPrecipitation.Style.class, string(value, "style", "RAIN")),
				texture,
				integer(value, "color", 0xFFFFFF),
				number(value, "opacity", 1),
				number(value, "density", 1),
				number(value, "speed", 1),
				number(value, "wind", 0),
				number(value, "width", 1),
				value.has("glow") && value.get("glow").getAsBoolean(),
				string(value, "particle", null),
				integer(value, "particlesPerTick", 0),
				number(value, "particleFall", 0.3F),
				string(value, "ground", null),
				integer(value, "groundPerTick", 0),
				!value.has("replaceVanilla") || value.get("replaceVanilla").getAsBoolean());
	}

	private static JsonObject encodeTint(DynamicSkyTint t) {
		JsonObject value = new JsonObject();
		value.addProperty("skyColor", t.skyColor());
		value.addProperty("skyStrength", t.skyStrength());
		value.addProperty("fogColor", t.fogColor());
		value.addProperty("fogStrength", t.fogStrength());
		value.addProperty("fogDistance", t.fogDistance());
		value.addProperty("cloudColor", t.cloudColor());
		value.addProperty("cloudStrength", t.cloudStrength());
		value.addProperty("cloudOpacity", t.cloudOpacity());
		value.addProperty("stars", t.stars());
		value.addProperty("starColor", t.starColor());
		value.addProperty("sunColor", t.sunColor());
		value.addProperty("sunAlpha", t.sunAlpha());
		value.addProperty("moonColor", t.moonColor());
		value.addProperty("moonAlpha", t.moonAlpha());
		value.addProperty("moonScale", t.moonScale());
		value.addProperty("light", t.light());
		value.addProperty("lightColor", t.lightColor());
		value.addProperty("lightStrength", t.lightStrength());
		value.addProperty("flashColor", t.flashColor());
		value.addProperty("flashesPerMinute", t.flashesPerMinute());
		return value;
	}

	private static DynamicSkyTint decodeTint(JsonObject v) {
		return new DynamicSkyTint(
				integer(v, "skyColor", 0), number(v, "skyStrength", 0),
				integer(v, "fogColor", 0), number(v, "fogStrength", 0), number(v, "fogDistance", 0),
				integer(v, "cloudColor", 0xFFFFFF), number(v, "cloudStrength", 0), number(v, "cloudOpacity", 1),
				number(v, "stars", -1), integer(v, "starColor", 0xFFFFFF),
				integer(v, "sunColor", 0xFFFFFF), number(v, "sunAlpha", 1),
				integer(v, "moonColor", 0xFFFFFF), number(v, "moonAlpha", 1), number(v, "moonScale", 1),
				number(v, "light", 1), integer(v, "lightColor", 0xFFFFFF), number(v, "lightStrength", 0),
				integer(v, "flashColor", 0xFFFFFF), number(v, "flashesPerMinute", 0));
	}

	private static JsonArray encodeObjects(List<DynamicSkyObject> objects) {
		JsonArray array = new JsonArray();
		for (DynamicSkyObject o : objects) {
			JsonObject value = new JsonObject();
			value.addProperty("kind", o.kind().name());
			value.addProperty("color", o.color());
			value.addProperty("secondary", o.secondary());
			value.addProperty("size", o.size());
			value.addProperty("elevation", o.elevation());
			value.addProperty("azimuth", o.azimuth());
			value.addProperty("motion", o.motion().name());
			value.addProperty("orbitDays", o.orbitDays());
			value.addProperty("glow", o.glow());
			value.addProperty("brightness", o.brightness());
			value.addProperty("phase", o.phase());
			value.addProperty("pattern", o.pattern().name());
			value.addProperty("ring", o.ring());
			value.addProperty("rate", o.rate());
			value.addProperty("visibility", o.visibility().name());
			value.addProperty("seed", o.seed());
			array.add(value);
		}
		return array;
	}

	private static List<DynamicSkyObject> decodeObjects(JsonArray array) {
		List<DynamicSkyObject> objects = new ArrayList<>();
		for (JsonElement element : array) {
			JsonObject v = element.getAsJsonObject();
			objects.add(new DynamicSkyObject(
					enumValue(DynamicSkyObject.Kind.class, string(v, "kind", "BODY")),
					integer(v, "color", 0xFFFFFF),
					integer(v, "secondary", 0xFFFFFF),
					number(v, "size", 5),
					number(v, "elevation", 30),
					number(v, "azimuth", 0),
					enumValue(DynamicSkyObject.Motion.class, string(v, "motion", "FIXED")),
					number(v, "orbitDays", 1),
					number(v, "glow", 0),
					number(v, "brightness", 1),
					number(v, "phase", 0),
					enumValue(DynamicSkyObject.Pattern.class, string(v, "pattern", "PLAIN")),
					integer(v, "ring", -1),
					number(v, "rate", 1),
					enumValue(DynamicSkyObject.Visibility.class, string(v, "visibility", "ALWAYS")),
					integer(v, "seed", 0)));
		}
		return objects;
	}

	private static <E extends Enum<E>> E enumValue(Class<E> type, String value) {
		try {
			return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException unknown) {
			return type.getEnumConstants()[0];
		}
	}

	private static String string(JsonObject object, String key, String fallback) {
		return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : fallback;
	}

	private static int integer(JsonObject object, String key, int fallback) {
		return object.has(key) ? object.get(key).getAsInt() : fallback;
	}

	private static float number(JsonObject object, String key, float fallback) {
		return object.has(key) ? object.get(key).getAsFloat() : fallback;
	}

	private static JsonArray strings(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}

	private static List<String> stringList(JsonObject object, String key) {
		List<String> result = new ArrayList<>();
		for (JsonElement element : array(object, key)) result.add(element.getAsString());
		return result;
	}

	private static JsonArray array(JsonObject object, String key) {
		return object.has(key) && object.get(key).isJsonArray() ? object.getAsJsonArray(key) : new JsonArray();
	}
}
