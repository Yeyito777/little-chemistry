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
		if (spec.portal() != null) {
			DynamicRealmPortal portal = spec.portal();
			JsonObject value = new JsonObject();
			value.addProperty("frame", portal.frame());
			value.addProperty("activation", portal.activation());
			value.addProperty("consume", portal.consume());
			value.addProperty("color", portal.color());
			value.addProperty("particle", portal.particle());
			if (portal.sound() != null) value.addProperty("sound", portal.sound());
			value.addProperty("delayTicks", portal.delayTicks());
			root.add("portal", value);
		}
		root.addProperty("platform", spec.platform());
		if (!spec.atmosphere().isNone()) root.add("atmosphere", AtmosphereJson.encode(spec.atmosphere()));
		return root;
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
		DynamicRealmPortal portal = null;
		if (root.has("portal")) {
			JsonObject value = root.getAsJsonObject("portal");
			portal = new DynamicRealmPortal(value.get("frame").getAsString(), value.get("activation").getAsString(),
					value.get("consume").getAsBoolean(), value.get("color").getAsInt(), value.get("particle").getAsString(),
					value.has("sound") ? value.get("sound").getAsString() : null, value.get("delayTicks").getAsInt());
		}
		return new DynamicDimensionSpec(root.get("slot").getAsInt(), terrain, biomes, sky, root.get("gravity").getAsFloat(),
				mobs, features, portal, root.get("platform").getAsString(),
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
