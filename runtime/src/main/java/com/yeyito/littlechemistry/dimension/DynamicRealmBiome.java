package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

/**
 * One biome of a realm: its ground cover, colours, weather, ambience, and share of the land.
 *
 * @param id              short id unique in the realm ([a-z0-9_], at most 32)
 * @param weight          share of the land against the realm's other biomes (1-100)
 * @param top             surface block on dry land (vanilla grass_block), {@code self}, {@code content:<name>}, or a
 *                        block id
 * @param filler          the few blocks under the surface and the sea floor (vanilla dirt)
 * @param skyColor        sky colour (RGB; vanilla overworld 0x78a7ff); darkens at night when the realm has a day cycle
 * @param fogColor        horizon fog colour (vanilla 0xc0d8ff)
 * @param waterColor      tint of water (vanilla 0x3f76e4)
 * @param waterFogColor   fog colour underwater (vanilla 0x050533)
 * @param grassColor      grass tint, or -1 for vanilla's temperature-based colour
 * @param foliageColor    leaf tint, or -1 for vanilla's
 * @param cloudColor      cloud colour ARGB (alpha 0 hides clouds; vanilla 0xccffffff)
 * @param fogDistance     how far one sees through the air in blocks (8-1024; vanilla effectively the render distance;
 *                        a misty realm 24-64), or 0 for vanilla
 * @param particle        ambient particle id drifting through the air (minecraft:white_ash, minecraft:end_rod,
 *                        minecraft:spore_blossom_air, minecraft:crimson_spore, ...), or null
 * @param particleDensity chance per block per tick of the ambient particle (0.0001-0.05; vanilla basalt deltas ash 0.118
 *                        is very dense, crimson forest spores 0.025, a gentle shimmer 0.002)
 * @param temperature     -1..2: below 0.15 it snows instead of rains; affects vanilla grass colour
 * @param precipitation   whether it rains/snows here when the overworld weather does
 * @param ambientLoop     looping ambient sound event id (minecraft:ambient.crimson_forest.loop,
 *                        minecraft:ambient.basalt_deltas.loop, minecraft:ambient.underwater.loop ...), or null
 * @param music           background music sound event id (minecraft:music.end, minecraft:music.nether.warped_forest,
 *                        minecraft:music.overworld.deep_dark ...), or null for the game default
 */
public record DynamicRealmBiome(String id, int weight, String top, String filler, int skyColor, int fogColor,
		int waterColor, int waterFogColor, int grassColor, int foliageColor, int cloudColor, float fogDistance,
		@Nullable String particle, float particleDensity, float temperature, boolean precipitation,
		@Nullable String ambientLoop, @Nullable String music) {
	public DynamicRealmBiome {
		if (id == null || !id.matches("[a-z0-9_]{1,32}")) {
			ValidationProblems.report("Realm biome id must be 1-32 characters of a-z, 0-9, _: " + id);
			id = "biome";
		}
		if (weight < 1 || weight > 100) ValidationProblems.report("Biome " + id + ": weight must be 1-100");
		top = RealmText.block(top == null ? "minecraft:grass_block" : top, "biome " + id + " top");
		filler = RealmText.block(filler == null ? "minecraft:dirt" : filler, "biome " + id + " filler");
		skyColor = RealmText.rgb(skyColor, "Biome " + id + " skyColor");
		fogColor = RealmText.rgb(fogColor, "Biome " + id + " fogColor");
		waterColor = RealmText.rgb(waterColor, "Biome " + id + " waterColor");
		waterFogColor = RealmText.rgb(waterFogColor, "Biome " + id + " waterFogColor");
		if (grassColor != -1) grassColor = RealmText.rgb(grassColor, "Biome " + id + " grassColor");
		if (foliageColor != -1) foliageColor = RealmText.rgb(foliageColor, "Biome " + id + " foliageColor");
		if (fogDistance != 0 && !(fogDistance >= 8 && fogDistance <= 1024)) {
			ValidationProblems.report("Biome " + id + ": fogDistance must be 8-1024 blocks (or 0 for vanilla)");
		}
		if (particle != null && particle.isBlank()) particle = null;
		if (particle != null) particle = RealmText.id(particle, "biome " + id + " particle", false);
		if (particle != null && !(particleDensity >= 0.0001F && particleDensity <= 0.05F)) {
			ValidationProblems.report("Biome " + id + ": particleDensity must be 0.0001-0.05");
		}
		if (!(temperature >= -1 && temperature <= 2)) ValidationProblems.report("Biome " + id + ": temperature must be -1..2");
		if (ambientLoop != null && ambientLoop.isBlank()) ambientLoop = null;
		if (ambientLoop != null) ambientLoop = RealmText.id(ambientLoop, "biome " + id + " ambientLoop", false);
		if (music != null && music.isBlank()) music = null;
		if (music != null) music = RealmText.id(music, "biome " + id + " music", false);
	}

	/** A plain biome: grass on dirt under an overworld-blue sky; change it with the {@code with...} methods. */
	public static DynamicRealmBiome of(String id) {
		return new DynamicRealmBiome(id, 10, "minecraft:grass_block", "minecraft:dirt", 0x78a7ff, 0xc0d8ff, 0x3f76e4,
				0x050533, -1, -1, 0xccffffff, 0, null, 0, 0.8F, true, null, null);
	}

	public DynamicRealmBiome withWeight(int value) {
		return new DynamicRealmBiome(id, value, top, filler, skyColor, fogColor, waterColor, waterFogColor, grassColor,
				foliageColor, cloudColor, fogDistance, particle, particleDensity, temperature, precipitation, ambientLoop, music);
	}

	/** Surface block and the blocks under it. */
	public DynamicRealmBiome withSurface(String topBlock, String fillerBlock) {
		return new DynamicRealmBiome(id, weight, topBlock, fillerBlock, skyColor, fogColor, waterColor, waterFogColor, grassColor,
				foliageColor, cloudColor, fogDistance, particle, particleDensity, temperature, precipitation, ambientLoop, music);
	}

	/** Sky and horizon fog colours (RGB). */
	public DynamicRealmBiome withSky(int sky, int fog) {
		return new DynamicRealmBiome(id, weight, top, filler, sky, fog, waterColor, waterFogColor, grassColor,
				foliageColor, cloudColor, fogDistance, particle, particleDensity, temperature, precipitation, ambientLoop, music);
	}

	/** Water tint and underwater fog colours (RGB). */
	public DynamicRealmBiome withWater(int water, int waterFog) {
		return new DynamicRealmBiome(id, weight, top, filler, skyColor, fogColor, water, waterFog, grassColor,
				foliageColor, cloudColor, fogDistance, particle, particleDensity, temperature, precipitation, ambientLoop, music);
	}

	/** Grass and foliage tints (RGB, -1 = vanilla). */
	public DynamicRealmBiome withPlants(int grass, int foliage) {
		return new DynamicRealmBiome(id, weight, top, filler, skyColor, fogColor, waterColor, waterFogColor, grass,
				foliage, cloudColor, fogDistance, particle, particleDensity, temperature, precipitation, ambientLoop, music);
	}

	/** Cloud colour, ARGB (alpha 0 = no clouds). */
	public DynamicRealmBiome withClouds(int argb) {
		return new DynamicRealmBiome(id, weight, top, filler, skyColor, fogColor, waterColor, waterFogColor, grassColor,
				foliageColor, argb, fogDistance, particle, particleDensity, temperature, precipitation, ambientLoop, music);
	}

	/** Visibility through the air in blocks (8-1024). */
	public DynamicRealmBiome withFogDistance(float blocks) {
		return new DynamicRealmBiome(id, weight, top, filler, skyColor, fogColor, waterColor, waterFogColor, grassColor,
				foliageColor, cloudColor, blocks, particle, particleDensity, temperature, precipitation, ambientLoop, music);
	}

	/** Ambient particles drifting in the air. */
	public DynamicRealmBiome withParticles(String particleId, float density) {
		return new DynamicRealmBiome(id, weight, top, filler, skyColor, fogColor, waterColor, waterFogColor, grassColor,
				foliageColor, cloudColor, fogDistance, particleId, density, temperature, precipitation, ambientLoop, music);
	}

	/** Temperature (-1..2) and whether rain or snow falls. */
	public DynamicRealmBiome withClimate(float value, boolean rainOrSnow) {
		return new DynamicRealmBiome(id, weight, top, filler, skyColor, fogColor, waterColor, waterFogColor, grassColor,
				foliageColor, cloudColor, fogDistance, particle, particleDensity, value, rainOrSnow, ambientLoop, music);
	}

	/** Looping ambient sound and background music (vanilla sound event ids; null for none/default). */
	public DynamicRealmBiome withSounds(@Nullable String loop, @Nullable String backgroundMusic) {
		return new DynamicRealmBiome(id, weight, top, filler, skyColor, fogColor, waterColor, waterFogColor, grassColor,
				foliageColor, cloudColor, fogDistance, particle, particleDensity, temperature, precipitation, loop, backgroundMusic);
	}
}
