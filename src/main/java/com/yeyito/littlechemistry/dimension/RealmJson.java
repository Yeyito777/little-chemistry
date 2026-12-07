package com.yeyito.littlechemistry.dimension;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.ambience.AtmosphereJson;
import com.yeyito.littlechemistry.worldgen.DynamicWorldgenJson;
import com.yeyito.littlechemistry.worldgen.DynamicWorldgenSpec;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Catalog JSON of {@link DynamicDimensionSpec} (catalog format 30+). */
public final class RealmJson {
	private RealmJson() {
	}

	public static JsonObject encode(DynamicDimensionSpec spec) {
		JsonObject root = new JsonObject();
		root.addProperty("slot", spec.slot());
		DynamicRealmTerrain terrain = spec.terrain();
		JsonObject land = new JsonObject();
		land.addProperty("style", terrain.style().name().toLowerCase(Locale.ROOT));
		land.addProperty("stone", terrain.stone());
		land.addProperty("fluid", terrain.fluid());
		land.addProperty("seaLevel", terrain.seaLevel());
		if (terrain.deep() != null) land.addProperty("deep", terrain.deep());
		land.addProperty("bedrockFloor", terrain.bedrockFloor());
		land.addProperty("bedrockRoof", terrain.bedrockRoof());
		land.add("flatLayers", strings(terrain.flatLayers()));
		if (terrain.generator() != null) {
			land.addProperty("generator", terrain.generator());
			land.addProperty("minY", terrain.minY());
			land.addProperty("height", terrain.height());
		}
		root.add("terrain", land);
		JsonArray biomes = new JsonArray();
		for (DynamicRealmBiome biome : spec.biomes()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", biome.id());
			value.addProperty("weight", biome.weight());
			value.addProperty("top", biome.top());
			value.addProperty("filler", biome.filler());
			value.addProperty("skyColor", biome.skyColor());
			value.addProperty("fogColor", biome.fogColor());
			value.addProperty("waterColor", biome.waterColor());
			value.addProperty("waterFogColor", biome.waterFogColor());
			value.addProperty("grassColor", biome.grassColor());
			value.addProperty("foliageColor", biome.foliageColor());
			value.addProperty("cloudColor", biome.cloudColor());
			value.addProperty("fogDistance", biome.fogDistance());
			if (biome.particle() != null) value.addProperty("particle", biome.particle());
			value.addProperty("particleDensity", biome.particleDensity());
			value.addProperty("temperature", biome.temperature());
			value.addProperty("precipitation", biome.precipitation());
			if (biome.ambientLoop() != null) value.addProperty("ambientLoop", biome.ambientLoop());
			if (biome.music() != null) value.addProperty("music", biome.music());
			biomes.add(value);
		}
		root.add("biomes", biomes);
		DynamicRealmSky sky = spec.sky();
		JsonObject skyJson = new JsonObject();
		skyJson.addProperty("skylight", sky.skylight());
		skyJson.addProperty("skybox", sky.skybox().name().toLowerCase(Locale.ROOT));
		skyJson.addProperty("fixedTime", sky.fixedTime());
		skyJson.addProperty("dayMinutes", sky.dayMinutes());
		skyJson.addProperty("ambientLight", sky.ambientLight());
		skyJson.addProperty("cloudHeight", sky.cloudHeight());
		root.add("sky", skyJson);
		root.addProperty("gravity", spec.gravity());
		JsonArray mobs = new JsonArray();
		for (DynamicRealmMob mob : spec.mobs()) {
			JsonObject value = new JsonObject();
			value.addProperty("entity", mob.entity());
			value.addProperty("weight", mob.weight());
			value.addProperty("minGroup", mob.minGroup());
			value.addProperty("maxGroup", mob.maxGroup());
			mobs.add(value);
		}
		root.add("mobs", mobs);
		JsonArray features = new JsonArray();
		for (DynamicRealmFeature feature : spec.features()) {
			JsonObject value = new JsonObject();
			value.addProperty("block", feature.block());
			DynamicWorldgenSpec rule = feature.ore() != null ? DynamicWorldgenSpec.natural().withOre(feature.ore())
					: DynamicWorldgenSpec.natural().withPatch(feature.patch());
			value.add("rule", DynamicWorldgenJson.encode(rule));
			features.add(value);
		}
		root.add("features", features);
		if (spec.portal() != null) root.add("portal", encodePortal(spec.portal()));
		root.addProperty("platform", spec.platform());
		if (!spec.rules().isVanilla()) root.add("rules", encodeRules(spec.rules()));
		if (!spec.arrival().equals(DynamicRealmArrival.safe())) root.add("arrival", encodeArrival(spec.arrival()));
		if (!spec.links().isEmpty()) {
			JsonArray links = new JsonArray();
			for (RealmLink link : spec.links()) links.add(encodeLink(link));
			root.add("links", links);
		}
		if (!spec.atmosphere().isNone()) root.add("atmosphere", AtmosphereJson.encode(spec.atmosphere()));
		return root;
	}

	static JsonObject encodePortal(DynamicRealmPortal portal) {
		JsonObject value = new JsonObject();
		value.addProperty("frame", portal.frame());
		value.addProperty("activation", portal.activation());
		value.addProperty("consume", portal.consume());
		value.addProperty("color", portal.color());
		value.addProperty("particle", portal.particle());
		if (portal.sound() != null) value.addProperty("sound", portal.sound());
		value.addProperty("delayTicks", portal.delayTicks());
		return value;
	}

	static DynamicRealmPortal decodePortal(JsonObject value) {
		return new DynamicRealmPortal(value.get("frame").getAsString(), value.get("activation").getAsString(),
				bool(value, "consume", false), value.has("color") ? value.get("color").getAsInt() : 0x8a4cff,
				string(value, "particle"), string(value, "sound"), value.has("delayTicks") ? value.get("delayTicks").getAsInt() : 60);
	}

	public static JsonObject encodeRules(DynamicRealmRules rules) {
		JsonObject value = new JsonObject();
		if (rules.breakBlocks() != null) value.addProperty("breakBlocks", rules.breakBlocks());
		if (!rules.breakable().isEmpty()) value.add("breakable", strings(rules.breakable()));
		if (rules.placeBlocks() != null) value.addProperty("placeBlocks", rules.placeBlocks());
		if (!rules.placeable().isEmpty()) value.add("placeable", strings(rules.placeable()));
		if (rules.gamemode() != null) value.addProperty("gamemode", rules.gamemode());
		if (rules.restoreGamemode()) value.addProperty("restoreGamemode", true);
		if (rules.respawn() != null) value.addProperty("respawn", rules.respawn());
		if (rules.respawnDimension() != null) value.addProperty("respawnDimension", rules.respawnDimension());
		if (rules.respawnAt() != null) value.add("respawnAt", encodeArrival(rules.respawnAt()));
		if (rules.weather() != null) value.addProperty("weather", rules.weather());
		if (rules.setSpawn() != null) value.addProperty("setSpawn", rules.setSpawn());
		if (rules.fallDamage() != null) value.addProperty("fallDamage", rules.fallDamage());
		if (rules.hunger() != null) value.addProperty("hunger", rules.hunger());
		if (!rules.gameRules().isEmpty()) {
			JsonObject gameRules = new JsonObject();
			new java.util.TreeMap<>(rules.gameRules()).forEach(gameRules::addProperty);
			value.add("gameRules", gameRules);
		}
		return value;
	}

	public static DynamicRealmRules decodeRules(JsonObject value) {
		java.util.Map<String, String> gameRules = new java.util.LinkedHashMap<>();
		if (value.has("gameRules")) {
			value.getAsJsonObject("gameRules").entrySet().forEach(entry -> gameRules.put(entry.getKey(), entry.getValue().getAsString()));
		}
		return new DynamicRealmRules(boxedBool(value, "breakBlocks"), stringList(value.getAsJsonArray("breakable")),
				boxedBool(value, "placeBlocks"), stringList(value.getAsJsonArray("placeable")), string(value, "gamemode"),
				bool(value, "restoreGamemode", false), string(value, "respawn"), string(value, "respawnDimension"),
				value.has("respawnAt") ? decodeArrival(value.getAsJsonObject("respawnAt")) : null, string(value, "weather"),
				boxedBool(value, "setSpawn"), value.has("fallDamage") ? value.get("fallDamage").getAsFloat() : null,
				boxedBool(value, "hunger"), gameRules);
	}

	public static JsonObject encodeArrival(DynamicRealmArrival arrival) {
		JsonObject value = new JsonObject();
		value.addProperty("kind", arrival.kind().serialized());
		if (arrival.x() != 0) value.addProperty("x", arrival.x());
		if (arrival.y() != 0) value.addProperty("y", arrival.y());
		if (arrival.z() != 0) value.addProperty("z", arrival.z());
		value.addProperty("radius", arrival.radius());
		if (arrival.scale() != 1) value.addProperty("scale", arrival.scale());
		if (arrival.tag() != null) value.addProperty("tag", arrival.tag());
		if (!Float.isNaN(arrival.yaw())) value.addProperty("yaw", arrival.yaw());
		if (arrival.effect() != null) value.addProperty("effect", arrival.effect());
		if (arrival.sound() != null) value.addProperty("sound", arrival.sound());
		return value;
	}

	public static DynamicRealmArrival decodeArrival(JsonObject value) {
		DynamicRealmArrival.Kind kind = DynamicRealmArrival.Kind.parse(value.has("kind") ? value.get("kind").getAsString() : "safe");
		int defaultRadius = kind == DynamicRealmArrival.Kind.POINT ? 64 : kind == DynamicRealmArrival.Kind.SAFE
				|| kind == DynamicRealmArrival.Kind.RELATIVE ? 24 : 0;
		return new DynamicRealmArrival(kind, number(value, "x", 0), number(value, "y", 0), number(value, "z", 0),
				value.has("radius") ? value.get("radius").getAsInt() : defaultRadius, number(value, "scale", 1),
				string(value, "tag"), value.has("yaw") ? value.get("yaw").getAsFloat() : Float.NaN, string(value, "effect"),
				string(value, "sound"));
	}

	public static JsonObject encodeExit(RealmExit exit) {
		JsonObject value = new JsonObject();
		value.addProperty("kind", exit.kind().serialized());
		if (exit.kind().boxed()) {
			JsonArray from = new JsonArray();
			from.add(exit.x1());
			from.add(exit.y1());
			from.add(exit.z1());
			JsonArray to = new JsonArray();
			to.add(exit.x2());
			to.add(exit.y2());
			to.add(exit.z2());
			value.add("from", from);
			value.add("to", to);
		}
		if (exit.kind() == RealmExit.Kind.BELOW || exit.kind() == RealmExit.Kind.ABOVE) value.addProperty("y", exit.y());
		if (exit.ticks() != 0) value.addProperty("ticks", exit.ticks());
		if (exit.portal() != null) value.add("portal", encodePortal(exit.portal()));
		return value;
	}

	public static RealmExit decodeExit(JsonObject value) {
		RealmExit.Kind kind = RealmExit.Kind.parse(value.has("kind") ? value.get("kind").getAsString() : "api");
		int[] a = triple(value, "from");
		int[] b = value.has("to") ? triple(value, "to") : a;
		return new RealmExit(kind, a[0], a[1], a[2], b[0], b[1], b[2], value.has("y") ? value.get("y").getAsInt() : 0,
				value.has("ticks") ? value.get("ticks").getAsInt() : 0,
				value.has("portal") ? decodePortal(value.getAsJsonObject("portal")) : null);
	}

	public static JsonObject encodeCondition(RealmCondition condition) {
		JsonObject value = new JsonObject();
		if (condition.sneaking() != null) value.addProperty("sneaking", condition.sneaking());
		if (condition.item() != null) value.addProperty("item", condition.item());
		if (condition.consume()) value.addProperty("consume", true);
		if (condition.tag() != null) value.addProperty("tag", condition.tag());
		if (condition.chance() != 1F) value.addProperty("chance", condition.chance());
		value.addProperty("cooldown", condition.cooldown());
		if (condition.entities()) value.addProperty("entities", true);
		if (condition.check() != null) value.addProperty("check", condition.check());
		return value;
	}

	public static RealmCondition decodeCondition(JsonObject value) {
		return new RealmCondition(boxedBool(value, "sneaking"), string(value, "item"), bool(value, "consume", false),
				string(value, "tag"), value.has("chance") ? value.get("chance").getAsFloat() : 1F,
				value.has("cooldown") ? value.get("cooldown").getAsInt() : RealmCondition.ALWAYS.cooldown(),
				bool(value, "entities", false), string(value, "check"));
	}

	public static JsonObject encodeLink(RealmLink link) {
		JsonObject value = new JsonObject();
		value.addProperty("id", link.id());
		value.addProperty("from", link.from());
		value.add("exit", encodeExit(link.exit()));
		value.addProperty("to", link.to());
		value.add("arrival", encodeArrival(link.arrival()));
		if (!link.condition().equals(RealmCondition.ALWAYS)) value.add("condition", encodeCondition(link.condition()));
		if (link.twoWay()) {
			value.addProperty("twoWay", true);
			if (link.backExit() != null) value.add("backExit", encodeExit(link.backExit()));
			if (link.backArrival() != null) value.add("backArrival", encodeArrival(link.backArrival()));
		}
		return value;
	}

	/** A link from JSON (the shape {@link #encodeLink} writes; commands and hosts use it too). */
	public static RealmLink decodeLink(JsonObject value) {
		boolean twoWay = bool(value, "twoWay", false);
		return new RealmLink(value.get("id").getAsString(), value.get("from").getAsString(),
				value.has("exit") ? decodeExit(value.getAsJsonObject("exit")) : RealmExit.api(), value.get("to").getAsString(),
				value.has("arrival") ? decodeArrival(value.getAsJsonObject("arrival")) : DynamicRealmArrival.safe(),
				value.has("condition") ? decodeCondition(value.getAsJsonObject("condition")) : RealmCondition.ALWAYS, twoWay,
				twoWay && value.has("backExit") ? decodeExit(value.getAsJsonObject("backExit")) : null,
				twoWay ? (value.has("backArrival") ? decodeArrival(value.getAsJsonObject("backArrival"))
						: DynamicRealmArrival.returnPoint()) : null);
	}

	private static int[] triple(JsonObject value, String key) {
		if (!value.has(key)) return new int[3];
		JsonArray array = value.getAsJsonArray(key);
		return new int[] {array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt()};
	}

	private static @org.jspecify.annotations.Nullable String string(JsonObject value, String key) {
		return value.has(key) && !value.get(key).isJsonNull() ? value.get(key).getAsString() : null;
	}

	private static @org.jspecify.annotations.Nullable Boolean boxedBool(JsonObject value, String key) {
		return value.has(key) && !value.get(key).isJsonNull() ? value.get(key).getAsBoolean() : null;
	}

	private static boolean bool(JsonObject value, String key, boolean fallback) {
		return value.has(key) && !value.get(key).isJsonNull() ? value.get(key).getAsBoolean() : fallback;
	}

	private static double number(JsonObject value, String key, double fallback) {
		return value.has(key) ? value.get(key).getAsDouble() : fallback;
	}

	public static DynamicDimensionSpec decode(JsonObject root) {
		JsonObject land = root.getAsJsonObject("terrain");
		DynamicRealmTerrain terrain = new DynamicRealmTerrain(
				DynamicTerrainStyle.valueOf(land.get("style").getAsString().toUpperCase(Locale.ROOT)),
				land.get("stone").getAsString(), land.get("fluid").getAsString(), land.get("seaLevel").getAsInt(),
				land.has("deep") ? land.get("deep").getAsString() : null, land.get("bedrockFloor").getAsBoolean(),
				land.get("bedrockRoof").getAsBoolean(), stringList(land.getAsJsonArray("flatLayers")),
				land.has("generator") ? land.get("generator").getAsString() : null,
				land.has("minY") ? land.get("minY").getAsInt() : DynamicRealmTerrain.VANILLA_MIN_Y,
				land.has("height") ? land.get("height").getAsInt() : DynamicRealmTerrain.VANILLA_HEIGHT);
		List<DynamicRealmBiome> biomes = new ArrayList<>();
		for (JsonElement element : root.getAsJsonArray("biomes")) {
			JsonObject value = element.getAsJsonObject();
			biomes.add(new DynamicRealmBiome(value.get("id").getAsString(), value.get("weight").getAsInt(),
					value.get("top").getAsString(), value.get("filler").getAsString(), value.get("skyColor").getAsInt(),
					value.get("fogColor").getAsInt(), value.get("waterColor").getAsInt(),
					value.get("waterFogColor").getAsInt(), value.get("grassColor").getAsInt(),
					value.get("foliageColor").getAsInt(), value.get("cloudColor").getAsInt(),
					value.get("fogDistance").getAsFloat(), value.has("particle") ? value.get("particle").getAsString() : null,
					value.get("particleDensity").getAsFloat(), value.get("temperature").getAsFloat(),
					value.get("precipitation").getAsBoolean(),
					value.has("ambientLoop") ? value.get("ambientLoop").getAsString() : null,
					value.has("music") ? value.get("music").getAsString() : null));
		}
		JsonObject skyJson = root.getAsJsonObject("sky");
		DynamicRealmSky sky = new DynamicRealmSky(skyJson.get("skylight").getAsBoolean(),
				DynamicSkybox.valueOf(skyJson.get("skybox").getAsString().toUpperCase(Locale.ROOT)),
				skyJson.get("fixedTime").getAsInt(), skyJson.get("dayMinutes").getAsFloat(),
				skyJson.get("ambientLight").getAsFloat(), skyJson.get("cloudHeight").getAsFloat());
		List<DynamicRealmMob> mobs = new ArrayList<>();
		for (JsonElement element : root.getAsJsonArray("mobs")) {
			JsonObject value = element.getAsJsonObject();
			mobs.add(new DynamicRealmMob(value.get("entity").getAsString(), value.get("weight").getAsInt(),
					value.get("minGroup").getAsInt(), value.get("maxGroup").getAsInt()));
		}
		List<DynamicRealmFeature> features = new ArrayList<>();
		for (JsonElement element : root.getAsJsonArray("features")) {
			JsonObject value = element.getAsJsonObject();
			DynamicWorldgenSpec rule = DynamicWorldgenJson.decode(value.getAsJsonObject("rule"));
			features.add(new DynamicRealmFeature(value.get("block").getAsString(),
					rule.ores().isEmpty() ? null : rule.ores().getFirst(),
					rule.patches().isEmpty() ? null : rule.patches().getFirst()));
		}
		DynamicRealmPortal portal = root.has("portal") ? decodePortal(root.getAsJsonObject("portal")) : null;
		List<RealmLink> links = new ArrayList<>();
		if (root.has("links")) for (JsonElement element : root.getAsJsonArray("links")) links.add(decodeLink(element.getAsJsonObject()));
		return new DynamicDimensionSpec(root.get("slot").getAsInt(), terrain, biomes, sky, root.get("gravity").getAsFloat(),
				mobs, features, portal, root.get("platform").getAsString(),
				root.has("rules") ? decodeRules(root.getAsJsonObject("rules")) : null,
				root.has("arrival") ? decodeArrival(root.getAsJsonObject("arrival")) : null, links,
				root.has("atmosphere") ? AtmosphereJson.decode(root.getAsJsonObject("atmosphere")) : null);
	}

	private static JsonArray strings(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}

	private static List<String> stringList(JsonArray array) {
		List<String> result = new ArrayList<>();
		if (array != null) for (JsonElement element : array) result.add(element.getAsString());
		return result;
	}
}
