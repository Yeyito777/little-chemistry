package com.yeyito.littlechemistry.worldgen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Catalog JSON of {@link DynamicWorldgenSpec} (catalog format 30+). */
public final class DynamicWorldgenJson {
	private DynamicWorldgenJson() {
	}

	public static JsonObject encode(DynamicWorldgenSpec spec) {
		JsonObject root = new JsonObject();
		root.addProperty("slot", spec.slot());
		JsonArray ores = new JsonArray();
		for (DynamicOreVein ore : spec.ores()) {
			JsonObject value = new JsonObject();
			value.addProperty("minY", ore.minY());
			value.addProperty("maxY", ore.maxY());
			value.addProperty("size", ore.size());
			value.addProperty("veinsPerChunk", ore.veinsPerChunk());
			value.addProperty("triangle", ore.triangle());
			value.add("replaces", strings(ore.replaces()));
			value.addProperty("airExposure", ore.airExposure());
			value.add("where", encodeFilter(ore.where()));
			ores.add(value);
		}
		root.add("ores", ores);
		JsonArray patches = new JsonArray();
		for (DynamicPlantPatch patch : spec.patches()) {
			JsonObject value = new JsonObject();
			value.addProperty("placement", patch.placement().serializedName());
			value.addProperty("patchesPerChunk", patch.patchesPerChunk());
			value.addProperty("tries", patch.tries());
			value.addProperty("spread", patch.spread());
			value.addProperty("minY", patch.minY());
			value.addProperty("maxY", patch.maxY());
			value.add("on", strings(patch.on()));
			value.addProperty("randomStage", patch.randomStage());
			value.add("where", encodeFilter(patch.where()));
			patches.add(value);
		}
		root.add("patches", patches);
		if (spec.growth() != null) {
			DynamicGrowthSpec growth = spec.growth();
			JsonObject value = new JsonObject();
			JsonArray stages = new JsonArray();
			growth.stages().forEach(stage -> stages.add(encodeTexture(stage)));
			value.add("stages", stages);
			value.addProperty("minutesPerStage", growth.minutesPerStage());
			value.addProperty("minLight", growth.minLight());
			value.add("soil", strings(growth.soil()));
			value.addProperty("bonemeal", growth.bonemeal());
			if (growth.matureStructure() != null) value.addProperty("matureStructure", growth.matureStructure());
			if (growth.tree() != null) value.add("tree", encodeTree(growth.tree()));
			root.add("growth", value);
		}
		JsonArray structures = new JsonArray();
		for (DynamicStructureTemplate structure : spec.structures()) {
			JsonObject value = new JsonObject();
			value.addProperty("id", structure.id());
			JsonObject palette = new JsonObject();
			structure.palette().forEach(palette::addProperty);
			value.add("palette", palette);
			JsonArray layers = new JsonArray();
			structure.layers().forEach(layer -> layers.add(strings(layer)));
			value.add("layers", layers);
			JsonArray loot = new JsonArray();
			for (DynamicStructureLoot entry : structure.loot()) {
				JsonObject item = new JsonObject();
				item.addProperty("item", entry.item());
				item.addProperty("min", entry.min());
				item.addProperty("max", entry.max());
				item.addProperty("chance", entry.chance());
				loot.add(item);
			}
			value.add("loot", loot);
			value.addProperty("placement", structure.placement().serializedName());
			value.addProperty("rarity", structure.rarity());
			value.addProperty("minY", structure.minY());
			value.addProperty("maxY", structure.maxY());
			value.addProperty("maxSlope", structure.maxSlope());
			value.addProperty("sink", structure.sink());
			if (structure.foundation() != null) value.addProperty("foundation", structure.foundation());
			value.addProperty("rotate", structure.rotate());
			value.add("where", encodeFilter(structure.where()));
			structures.add(value);
		}
		root.add("structures", structures);
		JsonArray spawns = new JsonArray();
		for (DynamicMobSpawn spawn : spec.spawns()) {
			JsonObject value = new JsonObject();
			value.addProperty("placement", spawn.placement().serializedName());
			value.addProperty("weight", spawn.weight());
			value.addProperty("minGroup", spawn.minGroup());
			value.addProperty("maxGroup", spawn.maxGroup());
			value.addProperty("minLight", spawn.minLight());
			value.addProperty("maxLight", spawn.maxLight());
			value.addProperty("time", spawn.time().serializedName());
			value.addProperty("minY", spawn.minY());
			value.addProperty("maxY", spawn.maxY());
			value.addProperty("maxNearby", spawn.maxNearby());
			value.add("where", encodeFilter(spawn.where()));
			spawns.add(value);
		}
		root.add("spawns", spawns);
		if (spec.deepslateTexture() != null) root.add("deepslateTexture", encodeTexture(spec.deepslateTexture()));
		root.addProperty("minExperience", spec.minExperience());
		root.addProperty("maxExperience", spec.maxExperience());
		return root;
	}

	public static DynamicWorldgenSpec decode(JsonObject root) {
		List<DynamicOreVein> ores = new ArrayList<>();
		for (JsonElement element : array(root, "ores")) {
			JsonObject value = element.getAsJsonObject();
			ores.add(new DynamicOreVein(value.get("minY").getAsInt(), value.get("maxY").getAsInt(), value.get("size").getAsInt(),
					value.get("veinsPerChunk").getAsFloat(), value.get("triangle").getAsBoolean(), stringList(value, "replaces"),
					value.get("airExposure").getAsFloat(), decodeFilter(value.getAsJsonObject("where"))));
		}
		List<DynamicPlantPatch> patches = new ArrayList<>();
		for (JsonElement element : array(root, "patches")) {
			JsonObject value = element.getAsJsonObject();
			patches.add(new DynamicPlantPatch(DynamicNaturalPlacement.parse(value.get("placement").getAsString()),
					value.get("patchesPerChunk").getAsFloat(), value.get("tries").getAsInt(), value.get("spread").getAsInt(),
					value.get("minY").getAsInt(), value.get("maxY").getAsInt(), stringList(value, "on"),
					value.get("randomStage").getAsBoolean(), decodeFilter(value.getAsJsonObject("where"))));
		}
		DynamicGrowthSpec growth = null;
		if (root.has("growth")) {
			JsonObject value = root.getAsJsonObject("growth");
			List<DynamicTextureSpec> stages = new ArrayList<>();
			for (JsonElement stage : value.getAsJsonArray("stages")) stages.add(decodeTexture(stage.getAsJsonObject()));
			growth = new DynamicGrowthSpec(stages, value.get("minutesPerStage").getAsFloat(), value.get("minLight").getAsInt(),
					stringList(value, "soil"), value.get("bonemeal").getAsBoolean(),
					value.has("matureStructure") ? value.get("matureStructure").getAsString() : null,
					value.has("tree") ? decodeTree(value.getAsJsonObject("tree")) : null);
		}
		List<DynamicStructureTemplate> structures = new ArrayList<>();
		for (JsonElement element : array(root, "structures")) {
			JsonObject value = element.getAsJsonObject();
			Map<String, String> palette = new LinkedHashMap<>();
			value.getAsJsonObject("palette").entrySet().forEach(entry -> palette.put(entry.getKey(), entry.getValue().getAsString()));
			List<List<String>> layers = new ArrayList<>();
			for (JsonElement layer : value.getAsJsonArray("layers")) {
				List<String> rows = new ArrayList<>();
				layer.getAsJsonArray().forEach(row -> rows.add(row.getAsString()));
				layers.add(rows);
			}
			List<DynamicStructureLoot> loot = new ArrayList<>();
			for (JsonElement entry : array(value, "loot")) {
				JsonObject item = entry.getAsJsonObject();
				loot.add(new DynamicStructureLoot(item.get("item").getAsString(), item.get("min").getAsInt(),
						item.get("max").getAsInt(), item.get("chance").getAsFloat()));
			}
			structures.add(new DynamicStructureTemplate(value.get("id").getAsString(), palette, layers, loot,
					DynamicStructurePlacement.parse(value.get("placement").getAsString()), value.get("rarity").getAsInt(),
					value.get("minY").getAsInt(), value.get("maxY").getAsInt(), value.get("maxSlope").getAsInt(),
					value.get("sink").getAsInt(), value.has("foundation") ? value.get("foundation").getAsString() : null,
					value.get("rotate").getAsBoolean(), decodeFilter(value.getAsJsonObject("where"))));
		}
		List<DynamicMobSpawn> spawns = new ArrayList<>();
		for (JsonElement element : array(root, "spawns")) {
			JsonObject value = element.getAsJsonObject();
			spawns.add(new DynamicMobSpawn(DynamicSpawnPlacement.parse(value.get("placement").getAsString()),
					value.get("weight").getAsInt(), value.get("minGroup").getAsInt(), value.get("maxGroup").getAsInt(),
					value.get("minLight").getAsInt(), value.get("maxLight").getAsInt(),
					DynamicSpawnTime.parse(value.get("time").getAsString()), value.get("minY").getAsInt(),
					value.get("maxY").getAsInt(), value.get("maxNearby").getAsInt(), decodeFilter(value.getAsJsonObject("where"))));
		}
		DynamicTextureSpec deepslate = root.has("deepslateTexture") ? decodeTexture(root.getAsJsonObject("deepslateTexture")) : null;
		return new DynamicWorldgenSpec(root.get("slot").getAsInt(), ores, patches, growth, structures, spawns, deepslate,
				root.get("minExperience").getAsInt(), root.get("maxExperience").getAsInt());
	}

	private static JsonObject encodeTree(DynamicTreeSpec tree) {
		JsonObject value = new JsonObject();
		value.addProperty("trunk", tree.trunk());
		value.addProperty("minHeight", tree.minHeight());
		value.addProperty("maxHeight", tree.maxHeight());
		value.addProperty("canopy", tree.canopy().serializedName());
		value.addProperty("radius", tree.radius());
		value.add("leaves", encodeTexture(tree.leaves()));
		if (tree.fruit() != null) {
			DynamicFruitSpec fruit = tree.fruit();
			JsonObject encoded = new JsonObject();
			encoded.addProperty("item", fruit.item());
			JsonArray stages = new JsonArray();
			fruit.stages().forEach(stage -> stages.add(encodeTexture(stage)));
			encoded.add("stages", stages);
			encoded.addProperty("minutesToRipen", fruit.minutesToRipen());
			encoded.addProperty("bearing", fruit.bearing());
			encoded.addProperty("minCount", fruit.minCount());
			encoded.addProperty("maxCount", fruit.maxCount());
			value.add("fruit", encoded);
		}
		return value;
	}

	private static DynamicTreeSpec decodeTree(JsonObject value) {
		DynamicFruitSpec fruit = null;
		if (value.has("fruit")) {
			JsonObject encoded = value.getAsJsonObject("fruit");
			List<DynamicTextureSpec> stages = new ArrayList<>();
			for (JsonElement stage : array(encoded, "stages")) stages.add(decodeTexture(stage.getAsJsonObject()));
			fruit = new DynamicFruitSpec(encoded.get("item").getAsString(), stages, encoded.get("minutesToRipen").getAsFloat(),
					encoded.get("bearing").getAsFloat(), encoded.get("minCount").getAsInt(), encoded.get("maxCount").getAsInt());
		}
		return new DynamicTreeSpec(value.get("trunk").getAsString(), value.get("minHeight").getAsInt(),
				value.get("maxHeight").getAsInt(), DynamicTreeSpec.Canopy.parse(value.get("canopy").getAsString()),
				value.get("radius").getAsInt(), decodeTexture(value.getAsJsonObject("leaves")), fruit);
	}

	private static JsonObject encodeFilter(DynamicBiomeFilter filter) {
		JsonObject value = new JsonObject();
		value.add("dimensions", strings(filter.dimensions()));
		value.add("biomes", strings(filter.biomes()));
		value.add("excluded", strings(filter.excluded()));
		return value;
	}

	private static DynamicBiomeFilter decodeFilter(JsonObject value) {
		if (value == null) return DynamicBiomeFilter.overworld();
		return new DynamicBiomeFilter(stringList(value, "dimensions"), stringList(value, "biomes"), stringList(value, "excluded"));
	}

	private static JsonObject encodeTexture(DynamicTextureSpec texture) {
		JsonObject encoded = new JsonObject();
		encoded.add("palette", strings(texture.palette()));
		encoded.add("rows", strings(texture.rows()));
		return encoded;
	}

	private static DynamicTextureSpec decodeTexture(JsonObject encoded) {
		return new DynamicTextureSpec(stringList(encoded, "palette"), stringList(encoded, "rows"));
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
