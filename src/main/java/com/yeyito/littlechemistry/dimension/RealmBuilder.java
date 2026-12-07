package com.yeyito.littlechemistry.dimension;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.fluid.DynamicFluids;
import com.yeyito.littlechemistry.worldgen.NaturalPool;
import com.yeyito.littlechemistry.worldgen.NaturalSlots;
import com.yeyito.littlechemistry.worldgen.NaturalWorldgen;
import com.yeyito.littlechemistry.worldgen.WorldgenBlocks;
import com.yeyito.littlechemistry.worldgen.WorldgenRefs;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Builds a realm's registry values and chunk generator from its {@link DynamicDimensionSpec}. Values are written as the
 * same JSON a data pack would hold and decoded with Minecraft's own codecs against the live registries, so every
 * vanilla field validates exactly as it would in a data pack and verify reports the codec's own message.
 */
public final class RealmBuilder {
	/** Vertical range shared by every realm carrier (see tools/realm_carriers.py). */
	public static final int MIN_Y = -64;
	public static final int HEIGHT = 384;

	private RealmBuilder() {
	}

	// ---- keys

	public static ResourceKey<DimensionType> dimensionTypeKey(int slot) {
		return ResourceKey.create(Registries.DIMENSION_TYPE, LittleChemistry.id("realm_" + slot));
	}

	public static ResourceKey<Biome> biomeKey(int slot, int biome) {
		return ResourceKey.create(Registries.BIOME, LittleChemistry.id("realm_" + slot + "_" + biome));
	}

	public static ResourceKey<net.minecraft.world.clock.WorldClock> clockKey(int slot) {
		return ResourceKey.create(Registries.WORLD_CLOCK, LittleChemistry.id("realm_" + slot));
	}

	// ---- dimension type

	/**
	 * Lowest y of a realm (the terrain's own range; every carrier can hold any range because its bound dimension type
	 * is synced to clients in full).
	 */
	public static int minY(DynamicDimensionSpec spec) {
		return spec.terrain().minY();
	}

	/** Height of a realm (multiple of 16, at most 4064 with {@link #minY}). */
	public static int height(DynamicDimensionSpec spec) {
		return spec.terrain().height();
	}

	static JsonObject dimensionTypeJson(DynamicDimensionSpec spec, int slot) {
		DynamicRealmSky sky = spec.sky();
		JsonObject root = new JsonObject();
		root.addProperty("ambient_light", sky.ambientLight());
		JsonObject attributes = new JsonObject();
		boolean setSpawn = Boolean.TRUE.equals(spec.rules().setSpawn());
		JsonObject bed = new JsonObject();
		bed.addProperty("can_set_spawn", setSpawn ? "always" : "never");
		bed.addProperty("can_sleep", setSpawn ? "when_dark" : "never");
		JsonObject message = new JsonObject();
		message.addProperty("translate", "block.minecraft.bed.no_sleep");
		bed.add("error_message", message);
		JsonObject straw = bed.deepCopy();
		if (setSpawn) {
			straw.addProperty("can_set_spawn", "never");
			straw.addProperty("destroy_on_leave", true);
		}
		attributes.add("minecraft:gameplay/bed_rule", bed);
		attributes.add("minecraft:gameplay/straw_bed_rule", straw);
		attributes.addProperty("minecraft:gameplay/respawn_anchor_works", setSpawn);
		attributes.addProperty("minecraft:gameplay/can_start_raid", false);
		attributes.addProperty("minecraft:gameplay/nether_portal_spawns_piglin", false);
		root.add("attributes", attributes);
		root.addProperty("cardinal_light", sky.skylight() ? "default" : "nether");
		root.addProperty("coordinate_scale", 1.0);
		root.addProperty("default_clock", LittleChemistry.id("realm_" + slot).toString());
		root.addProperty("has_ceiling", !sky.skylight());
		root.addProperty("has_ender_dragon_fight", false);
		root.addProperty("has_skylight", sky.skylight());
		root.addProperty("height", height(spec));
		root.addProperty("infiniburn", "#minecraft:infiniburn_overworld");
		root.addProperty("logical_height", height(spec));
		root.addProperty("min_y", minY(spec));
		root.addProperty("monster_spawn_block_light_limit", 0);
		JsonObject light = new JsonObject();
		light.addProperty("type", "minecraft:uniform");
		light.addProperty("max_inclusive", 7);
		light.addProperty("min_inclusive", 0);
		root.add("monster_spawn_light_level", light);
		root.addProperty("skybox", sky.skybox().serialized());
		JsonArray timelines = new JsonArray();
		timelines.add(LittleChemistry.id("realm_" + slot + "_day").toString());
		timelines.add(LittleChemistry.id("realm_" + slot + "_moon").toString());
		root.add("timelines", timelines);
		return root;
	}

	public static DimensionType dimensionType(RegistryAccess access, DynamicDimensionSpec spec, int slot) {
		return decode(DimensionType.DIRECT_CODEC, access, dimensionTypeJson(spec, slot), "realm dimension type");
	}

	// ---- biomes

	static JsonObject biomeJson(RegistryAccess access, DynamicDimensionSpec spec, DynamicRealmBiome biome,
			@Nullable DynamicContentDefinition owner, Map<String, DynamicContentDefinition> catalog,
			Consumer<String> problems) {
		JsonObject root = new JsonObject();
		root.addProperty("temperature", biome.temperature());
		root.addProperty("downfall", biome.precipitation() ? 0.5F : 0F);
		root.addProperty("has_precipitation", biome.precipitation());
		JsonObject effects = new JsonObject();
		effects.addProperty("water_color", RealmText.hex(biome.waterColor()));
		if (biome.grassColor() >= 0) effects.addProperty("grass_color", RealmText.hex(biome.grassColor()));
		if (biome.foliageColor() >= 0) effects.addProperty("foliage_color", RealmText.hex(biome.foliageColor()));
		root.add("effects", effects);
		JsonObject attributes = new JsonObject();
		attributes.addProperty("minecraft:visual/sky_color", RealmText.hex(biome.skyColor()));
		attributes.addProperty("minecraft:visual/fog_color", RealmText.hex(biome.fogColor()));
		attributes.addProperty("minecraft:visual/water_fog_color", RealmText.hex(biome.waterFogColor()));
		attributes.addProperty("minecraft:visual/cloud_color", String.format(Locale.ROOT, "#%08x", biome.cloudColor()));
		attributes.addProperty("minecraft:visual/cloud_height", spec.sky().cloudHeight());
		if (!spec.sky().skylight()) {
			attributes.addProperty("minecraft:visual/ambient_light_color", RealmText.hex(dim(biome.fogColor(), 0.3F)));
		}
		if (biome.fogDistance() > 0) {
			attributes.addProperty("minecraft:visual/fog_start_distance", Math.max(0F, biome.fogDistance() * 0.1F));
			attributes.addProperty("minecraft:visual/fog_end_distance", biome.fogDistance());
		}
		if (biome.particle() != null) {
			JsonArray particles = new JsonArray();
			JsonObject particle = new JsonObject();
			JsonObject type = new JsonObject();
			type.addProperty("type", biome.particle());
			particle.add("particle", type);
			particle.addProperty("probability", biome.particleDensity());
			particles.add(particle);
			attributes.add("minecraft:visual/ambient_particles", particles);
		}
		if (biome.ambientLoop() != null) {
			JsonObject sounds = new JsonObject();
			sounds.addProperty("loop", biome.ambientLoop());
			attributes.add("minecraft:audio/ambient_sounds", sounds);
		}
		if (biome.music() != null) {
			JsonObject music = new JsonObject();
			JsonObject track = new JsonObject();
			track.addProperty("sound", biome.music());
			track.addProperty("min_delay", 600);
			track.addProperty("max_delay", 6000);
			track.addProperty("replace_current_music", true);
			music.add("default", track);
			attributes.add("minecraft:audio/background_music", music);
		}
		JsonObject byCategory = new JsonObject();
		for (DynamicRealmMob mob : spec.mobs()) {
			if (mob.generated()) continue;
			Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.tryParse(mob.entity()));
			if (type.isEmpty()) {
				problems.accept("Realm mob " + mob.entity() + " is not an entity");
				continue;
			}
			String category = type.get().getCategory().getSerializedName();
			if (category.equals("misc")) {
				problems.accept("Realm mob " + mob.entity() + " is not a mob that spawns naturally");
				continue;
			}
			JsonArray list = byCategory.has(category) ? byCategory.getAsJsonArray(category) : new JsonArray();
			JsonObject entry = new JsonObject();
			entry.addProperty("type", mob.entity());
			JsonObject count = new JsonObject();
			count.addProperty("type", "minecraft:uniform");
			count.addProperty("min_inclusive", mob.minGroup());
			count.addProperty("max_inclusive", mob.maxGroup());
			entry.add("count", count);
			entry.addProperty("weight", mob.weight());
			list.add(entry);
			byCategory.add(category, list);
		}
		JsonObject spawns = new JsonObject();
		JsonObject argument = new JsonObject();
		argument.add("spawn_costs", new JsonObject());
		argument.add("spawns_by_category", byCategory);
		spawns.add("argument", argument);
		spawns.addProperty("modifier", "override");
		attributes.add("minecraft:gameplay/natural_mob_spawns", spawns);
		root.add("attributes", attributes);
		root.add("carvers", new JsonArray());
		JsonArray features = new JsonArray();
		for (int step = 0; step < 11; step++) features.add(new JsonArray());
		root.add("features", features);
		return root;
	}

	/**
	 * The bound value of a biome carrier: the spec's climate, colours, and attributes, with the carrier's own generation
	 * settings (the invented-feature hooks every biome has) kept.
	 */
	public static Biome biome(RegistryAccess access, DynamicDimensionSpec spec, DynamicRealmBiome biome,
			@Nullable DynamicContentDefinition owner, Map<String, DynamicContentDefinition> catalog, @Nullable Biome carrier,
			boolean client, Consumer<String> problems) {
		JsonObject json = biomeJson(access, spec, biome, owner, catalog, problems);
		if (client) {
			// Clients hold no feature registries; their biomes carry only what the network codec syncs.
			json.remove("carvers");
			json.remove("features");
		}
		Biome decoded = decode(client ? Biome.NETWORK_CODEC : Biome.DIRECT_CODEC, access, json, "realm biome " + biome.id());
		Biome.BiomeBuilder builder = new Biome.BiomeBuilder()
				.hasPrecipitation(biome.precipitation())
				.temperature(biome.temperature())
				.downfall(biome.precipitation() ? 0.5F : 0F)
				.specialEffects(decoded.getSpecialEffects())
				.putAttributes(decoded.getAttributes())
				.generationSettings(carrier == null ? decoded.getGenerationSettings() : carrier.getGenerationSettings());
		return builder.build();
	}

	// ---- blocks

	/**
	 * A terrain block reference resolved to the state written into chunks: vanilla states, a generated full-cube block's
	 * natural form, or a generated fluid's liquid block.
	 */
	public static BlockState terrainState(String reference, @Nullable DynamicContentDefinition owner,
			Map<String, DynamicContentDefinition> catalog, String what) {
		DynamicContentDefinition target = generated(reference, owner, catalog, what);
		if (target == null) return WorldgenRefs.state(reference);
		if (target.fluid() != null) return DynamicFluids.block(target.fluid().slot()).defaultBlockState();
		if (NaturalSlots.pool(target) == NaturalPool.CUBE) {
			return NaturalWorldgen.cube(target.worldgen().slot()).defaultBlockState();
		}
		throw new IllegalArgumentException(what + ": generated block " + target.name() + " has no natural form; terrain "
				+ "uses full_cube blocks whose worldgen spec has an ore or patch rule (or a generated fluid's bucket)");
	}

	/** Any block reference as a placeable source (platforms, return-portal frames): generated blocks of any shape. */
	public static WorldgenBlocks.Source placeable(String reference, @Nullable DynamicContentDefinition owner,
			Map<String, DynamicContentDefinition> catalog, String what) {
		DynamicContentDefinition target = generated(reference, owner, catalog, what);
		if (target == null) return new WorldgenBlocks.Vanilla(WorldgenRefs.state(reference));
		if (target.fluid() != null) throw new IllegalArgumentException(what + ": a fluid is not a solid block");
		return WorldgenBlocks.source(target);
	}

	static @Nullable DynamicContentDefinition generated(String reference, @Nullable DynamicContentDefinition owner,
			Map<String, DynamicContentDefinition> catalog, String what) {
		if (reference.equals("self")) {
			if (owner == null) throw new IllegalArgumentException(what + ": self needs a committed owner");
			return owner;
		}
		if (!reference.startsWith("content:")) return null;
		DynamicContentDefinition target = catalog.get(reference.substring("content:".length()));
		if (target == null) throw new IllegalArgumentException(what + ": generated content " + reference + " does not exist");
		return target;
	}

	private static JsonElement stateJson(BlockState state) {
		return BlockState.CODEC.encodeStart(JsonOps.INSTANCE, state).getOrThrow();
	}

	// ---- chunk generator

	/** The material rule: bedrock, then per-biome surface and filler, then deep rock; the rest is the default stone. */
	static JsonObject materialRuleJson(DynamicDimensionSpec spec, int slot, @Nullable DynamicContentDefinition owner,
			Map<String, DynamicContentDefinition> catalog) {
		DynamicRealmTerrain terrain = spec.terrain();
		JsonArray sequence = new JsonArray();
		if (terrain.bedrockRoof()) sequence.add("minecraft:bedrock_roof");
		if (terrain.bedrockFloor()) sequence.add("minecraft:bedrock_floor");
		for (int index = 0; index < spec.biomes().size(); index++) {
			DynamicRealmBiome biome = spec.biomes().get(index);
			JsonElement top = stateJson(terrainState(biome.top(), owner, catalog, "biome " + biome.id() + " top"));
			JsonElement filler = stateJson(terrainState(biome.filler(), owner, catalog, "biome " + biome.id() + " filler"));
			JsonArray cover = new JsonArray();
			cover.add(condition("minecraft:on_floor", sequenceOf(
					condition(waterAbove(), block(top)),
					block(filler))));
			cover.add(condition("minecraft:under_floor", block(filler)));
			JsonObject inBiome = new JsonObject();
			inBiome.addProperty("type", "minecraft:biome");
			inBiome.addProperty("biome_is", biomeKey(slot, index).identifier().toString());
			sequence.add(condition(inBiome, sequenceOf(cover)));
		}
		if (terrain.deep() != null) {
			JsonObject gradient = new JsonObject();
			gradient.addProperty("type", "minecraft:vertical_gradient");
			JsonObject falseAbove = new JsonObject();
			falseAbove.addProperty("absolute", 8);
			JsonObject trueBelow = new JsonObject();
			trueBelow.addProperty("absolute", 0);
			gradient.add("false_at_and_above", falseAbove);
			gradient.add("true_at_and_below", trueBelow);
			gradient.addProperty("random_name", LittleChemistry.id("realm_deep").toString());
			sequence.add(condition(gradient, block(stateJson(terrainState(terrain.deep(), owner, catalog, "terrain deep rock")))));
		}
		JsonObject root = new JsonObject();
		root.addProperty("type", "minecraft:sequence");
		root.add("sequence", sequence);
		return root;
	}

	private static JsonObject waterAbove() {
		JsonObject water = new JsonObject();
		water.addProperty("type", "minecraft:water");
		water.addProperty("add_stone_depth", false);
		water.addProperty("offset", -1);
		water.addProperty("surface_depth_multiplier", 0);
		return water;
	}

	private static JsonObject condition(JsonElement test, JsonElement then) {
		JsonObject condition = new JsonObject();
		condition.addProperty("type", "minecraft:condition");
		condition.add("if_true", test);
		condition.add("then_run", then);
		return condition;
	}

	private static JsonObject condition(String test, JsonElement then) {
		return condition(new com.google.gson.JsonPrimitive(test), then);
	}

	private static JsonObject sequenceOf(JsonElement... rules) {
		JsonArray array = new JsonArray();
		for (JsonElement rule : rules) array.add(rule);
		return sequenceOf(array);
	}

	private static JsonObject sequenceOf(JsonArray rules) {
		JsonObject sequence = new JsonObject();
		sequence.addProperty("type", "minecraft:sequence");
		sequence.add("sequence", rules);
		return sequence;
	}

	private static JsonObject block(JsonElement state) {
		JsonObject block = new JsonObject();
		block.addProperty("type", "minecraft:block");
		block.add("result_state", state);
		return block;
	}

	/** The realm's chunk generator over its bound biome carriers. */
	public static ChunkGenerator generator(RegistryAccess access, DynamicDimensionSpec spec, int slot, long seed,
			@Nullable DynamicContentDefinition owner, Map<String, DynamicContentDefinition> catalog) {
		HolderGetter<Biome> biomes = access.lookupOrThrow(Registries.BIOME);
		List<Holder<Biome>> holders = new ArrayList<>();
		List<Integer> weights = new ArrayList<>();
		for (int index = 0; index < spec.biomes().size(); index++) {
			holders.add(biomes.getOrThrow(biomeKey(slot, index)));
			weights.add(spec.biomes().get(index).weight());
		}
		DynamicRealmTerrain terrain = spec.terrain();
		if (terrain.generatedLevel()) {
			return com.yeyito.littlechemistry.levelgen.LevelChunkGenerator.create(owner == null ? "" : owner.name(), holders,
					weights, seed, terrain.minY(), terrain.height(), spec.platform());
		}
		if (!terrain.style().noise()) {
			FlatLevelGeneratorSettings flat = new FlatLevelGeneratorSettings(Optional.empty(), holders.getFirst(), List.of());
			List<FlatLayerInfo> layers = new ArrayList<>();
			for (String layer : terrain.flatLayers()) {
				BlockState state = terrainState(DynamicRealmTerrain.layerBlock(layer), owner, catalog, "flat layer");
				layers.add(new FlatLayerInfo(DynamicRealmTerrain.layerCount(layer), state.getBlock()));
			}
			FlatLevelGeneratorSettings settings = flat.withBiomeAndLayers(layers, Optional.empty(), holders.getFirst());
			if (terrain.style() == DynamicTerrainStyle.FLAT) settings.setDecoration();
			return new FlatLevelSource(settings);
		}
		NoiseGeneratorSettings preset = access.lookupOrThrow(Registries.NOISE_SETTINGS)
				.getValueOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.parse(terrain.style().preset())));
		Holder<MaterialRule> rule = decode(MaterialRule.HOLDER_CODEC, access, materialRuleJson(spec, slot, owner, catalog),
				"realm material rule");
		BlockState stone = terrainState(terrain.stone(), owner, catalog, "terrain stone");
		BlockState fluid = terrain.fluid().equals("minecraft:air") ? Blocks.AIR.defaultBlockState()
				: terrainState(terrain.fluid(), owner, catalog, "terrain fluid");
		NoiseGeneratorSettings settings = new NoiseGeneratorSettings(preset.noiseSettings(), stone, fluid,
				preset.noiseRouter(), rule, preset.spawnTarget(), terrain.effectiveSeaLevel(), false, preset.aquifers(),
				preset.useLegacyRandomSource(), preset.debugFunctions());
		return new NoiseBasedChunkGenerator(new RealmBiomeSource(holders, weights, seed), Holder.direct(settings));
	}

	/**
	 * The bare shape of a realm's noise terrain along x in [fromX, fromX + width) at z = 0, for previews: per column and
	 * height (from {@link #MIN_Y}) 0 = air, 1 = rock, 2 = fluid. Uses the style's preset with the realm's sea level and
	 * stand-in blocks, so it needs no committed content. Null for FLAT/VOID styles.
	 */
	public static byte @Nullable [][] shape(RegistryAccess access, DynamicRealmTerrain terrain, long seed, int fromX, int width) {
		if (!terrain.style().noise()) return null;
		NoiseGeneratorSettings preset = access.lookupOrThrow(Registries.NOISE_SETTINGS)
				.getValueOrThrow(ResourceKey.create(Registries.NOISE_SETTINGS, Identifier.parse(terrain.style().preset())));
		BlockState fluid = terrain.fluid().equals("minecraft:air") ? Blocks.AIR.defaultBlockState() : Blocks.WATER.defaultBlockState();
		NoiseGeneratorSettings settings = new NoiseGeneratorSettings(preset.noiseSettings(), Blocks.STONE.defaultBlockState(),
				fluid, preset.noiseRouter(), preset.materialRule(), preset.spawnTarget(), terrain.effectiveSeaLevel(), false,
				preset.aquifers(), preset.useLegacyRandomSource(), preset.debugFunctions());
		var biome = access.lookupOrThrow(Registries.BIOME).getOrThrow(biomeKey(0, 0));
		NoiseBasedChunkGenerator generator = new NoiseBasedChunkGenerator(
				new RealmBiomeSource(List.of(biome), List.of(1), seed), Holder.direct(settings));
		var random = net.minecraft.world.level.levelgen.RandomState.create(access.lookupOrThrow(Registries.NOISE), seed, settings);
		var height = net.minecraft.world.level.LevelHeightAccessor.create(MIN_Y, HEIGHT);
		byte[][] result = new byte[width][HEIGHT];
		for (int column = 0; column < width; column++) {
			var noise = generator.getBaseColumn(fromX + column, 0, height, random);
			for (int y = 0; y < HEIGHT; y++) {
				BlockState state = noise.getBlock(MIN_Y + y);
				result[column][y] = (byte) (state.isAir() ? 0 : state.getFluidState().isEmpty() ? 1 : 2);
			}
		}
		return result;
	}

	// ---- helpers

	static <T> T decode(Codec<T> codec, RegistryAccess access, JsonElement json, String what) {
		DataResult<T> result = codec.parse(RegistryOps.create(JsonOps.INSTANCE, access), json);
		return result.getOrThrow(message -> new IllegalArgumentException(what + ": " + message));
	}

	private static int dim(int rgb, float factor) {
		int r = (int) (((rgb >> 16) & 0xFF) * factor);
		int g = (int) (((rgb >> 8) & 0xFF) * factor);
		int b = (int) ((rgb & 0xFF) * factor);
		return r << 16 | g << 8 | b;
	}

	/** Every biome's bound value in order (for verify and binding). */
	static Map<Integer, Biome> biomes(RegistryAccess access, DynamicDimensionSpec spec, @Nullable DynamicContentDefinition owner,
			Map<String, DynamicContentDefinition> catalog, Consumer<String> problems) {
		Map<Integer, Biome> result = new LinkedHashMap<>();
		for (int index = 0; index < spec.biomes().size(); index++) {
			result.put(index, biome(access, spec, spec.biomes().get(index), owner, catalog, null, false, problems));
		}
		return result;
	}
}
