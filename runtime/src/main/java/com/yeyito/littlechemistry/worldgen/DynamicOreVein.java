package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.List;

/**
 * Veins of the block generated inside stone (or whatever {@code replaces} names) in chunks generated after it exists.
 * The block must be a plain full cube; it appears as its natural form (same texture, drops, hardness, tool, light).
 *
 * @param minY           lowest vein centre (-64..320)
 * @param maxY           highest vein centre, above {@code minY}
 * @param size           blocks per vein (1-32; vanilla diamond 4-8, iron 9, coal 17)
 * @param veinsPerChunk  average veins per chunk (0.01-24; fractions are chances: 0.25 = one vein in four chunks)
 * @param triangle       heights cluster around the middle of the range (vanilla iron/diamond) instead of uniform
 * @param replaces       block ids or #tags a vein may replace (default the stone and deepslate ore replaceables)
 * @param airExposure    0-1 chance to skip a block that touches air (vanilla diamonds 0.5, ancient debris 1)
 * @param where          dimensions and biomes
 */
public record DynamicOreVein(int minY, int maxY, int size, float veinsPerChunk, boolean triangle, List<String> replaces,
		float airExposure, DynamicBiomeFilter where) {
	public static final int MAX_SIZE = 32;
	/** Average generated blocks per chunk across one vein rule; vanilla coal is about 500, diamonds about 10. */
	public static final float MAX_BLOCKS_PER_CHUNK = 240;
	public static final List<String> STONE = List.of("#minecraft:stone_ore_replaceables", "#minecraft:deepslate_ore_replaceables");

	public DynamicOreVein {
		replaces = DynamicWorldgenText.blockRefs(replaces == null || replaces.isEmpty() ? STONE : replaces, "replaces", true);
		where = where == null ? DynamicBiomeFilter.overworld() : where;
		if (minY < -64 || maxY > 320 || minY >= maxY) ValidationProblems.report("Ore minY..maxY must lie in -64..320 with minY < maxY");
		if (size < 1 || size > MAX_SIZE) ValidationProblems.report("Ore vein size must be 1-" + MAX_SIZE);
		if (!(veinsPerChunk >= 0.01F && veinsPerChunk <= 24F)) ValidationProblems.report("Ore veinsPerChunk must be 0.01-24");
		if (size * veinsPerChunk > MAX_BLOCKS_PER_CHUNK) {
			ValidationProblems.report("Ore size x veinsPerChunk is " + Math.round(size * veinsPerChunk) + " blocks per chunk; "
					+ "the limit is " + (int) MAX_BLOCKS_PER_CHUNK);
		}
		if (!(airExposure >= 0F && airExposure <= 1F)) ValidationProblems.report("Ore airExposure must be 0-1");
		if (replaces.isEmpty()) ValidationProblems.report("An ore vein must replace at least one block");
	}

	/** Overworld veins in stone and deepslate. */
	public static DynamicOreVein stone(int minY, int maxY, int size, float veinsPerChunk) {
		return new DynamicOreVein(minY, maxY, size, veinsPerChunk, false, STONE, 0F, DynamicBiomeFilter.overworld());
	}

	/** Nether veins in netherrack. */
	public static DynamicOreVein nether(int minY, int maxY, int size, float veinsPerChunk) {
		return new DynamicOreVein(minY, maxY, size, veinsPerChunk, false, List.of("minecraft:netherrack"), 0F,
				DynamicBiomeFilter.nether());
	}

	/** End veins in end stone. */
	public static DynamicOreVein end(int minY, int maxY, int size, float veinsPerChunk) {
		return new DynamicOreVein(minY, maxY, size, veinsPerChunk, false, List.of("minecraft:end_stone"), 0F,
				DynamicBiomeFilter.end());
	}

	public DynamicOreVein withTriangle() {
		return new DynamicOreVein(minY, maxY, size, veinsPerChunk, true, replaces, airExposure, where);
	}

	public DynamicOreVein withReplaces(String... value) {
		return new DynamicOreVein(minY, maxY, size, veinsPerChunk, triangle, List.of(value), airExposure, where);
	}

	public DynamicOreVein withAirExposure(float value) {
		return new DynamicOreVein(minY, maxY, size, veinsPerChunk, triangle, replaces, value, where);
	}

	public DynamicOreVein withBiomes(DynamicBiomeFilter value) {
		return new DynamicOreVein(minY, maxY, size, veinsPerChunk, triangle, replaces, airExposure, value);
	}
}
