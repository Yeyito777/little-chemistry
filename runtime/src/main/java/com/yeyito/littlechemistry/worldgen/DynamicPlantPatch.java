package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.List;

/**
 * Scattered patches of the block: flowers, mushrooms, crystals, rocks, moss. Each patch makes {@code tries} attempts
 * within {@code spread} blocks of its centre; an attempt places one block where the spot fits.
 *
 * @param placement       SURFACE (on top of the ground, under open sky or trees), UNDERWATER (on the bottom of water),
 *                        CAVE_FLOOR or CAVE_CEILING (in air pockets below the surface, between minY and maxY)
 * @param patchesPerChunk average patches per chunk (0.005-16; fractions are chances)
 * @param tries           placement attempts per patch (1-64)
 * @param spread          horizontal radius of a patch (0-7)
 * @param minY            lowest y (caves; surface patches ignore it unless raised)
 * @param maxY            highest y
 * @param on              block ids or #tags the block must sit on (hang from, for CAVE_CEILING)
 * @param randomStage     growing plants appear at a random growth stage instead of mature
 * @param where           dimensions and biomes
 */
public record DynamicPlantPatch(DynamicNaturalPlacement placement, float patchesPerChunk, int tries, int spread,
		int minY, int maxY, List<String> on, boolean randomStage, DynamicBiomeFilter where) {
	public static final List<String> SOIL = List.of("#minecraft:dirt");
	public static final List<String> SEA_FLOOR = List.of("#minecraft:sand", "minecraft:gravel", "#minecraft:dirt", "minecraft:clay");
	public static final List<String> CAVE_ROCK = List.of("#minecraft:base_stone_overworld");

	public DynamicPlantPatch {
		if (placement == null) placement = DynamicNaturalPlacement.SURFACE;
		on = DynamicWorldgenText.blockRefs(on == null || on.isEmpty() ? defaultOn(placement) : on, "on", true);
		where = where == null ? DynamicBiomeFilter.overworld() : where;
		if (!(patchesPerChunk >= 0.005F && patchesPerChunk <= 16F)) ValidationProblems.report("Patch patchesPerChunk must be 0.005-16");
		if (tries < 1 || tries > 64) ValidationProblems.report("Patch tries must be 1-64");
		if (spread < 0 || spread > 7) ValidationProblems.report("Patch spread must be 0-7");
		if (minY < -64 || maxY > 320 || minY >= maxY) ValidationProblems.report("Patch minY..maxY must lie in -64..320 with minY < maxY");
	}

	static List<String> defaultOn(DynamicNaturalPlacement placement) {
		return switch (placement) {
			case SURFACE -> SOIL;
			case UNDERWATER -> SEA_FLOOR;
			case CAVE_FLOOR, CAVE_CEILING -> CAVE_ROCK;
		};
	}

	/** On grass/dirt at the surface. */
	public static DynamicPlantPatch surface(float patchesPerChunk, int tries, int spread) {
		return new DynamicPlantPatch(DynamicNaturalPlacement.SURFACE, patchesPerChunk, tries, spread, -64, 320, SOIL, false,
				DynamicBiomeFilter.overworld());
	}

	/** On sand, gravel, dirt, or clay at the bottom of water. */
	public static DynamicPlantPatch underwater(float patchesPerChunk, int tries, int spread) {
		return new DynamicPlantPatch(DynamicNaturalPlacement.UNDERWATER, patchesPerChunk, tries, spread, -64, 320, SEA_FLOOR,
				false, DynamicBiomeFilter.overworld());
	}

	/** On stone floors of caves between minY and maxY. */
	public static DynamicPlantPatch caveFloor(int minY, int maxY, float patchesPerChunk, int tries, int spread) {
		return new DynamicPlantPatch(DynamicNaturalPlacement.CAVE_FLOOR, patchesPerChunk, tries, spread, minY, maxY, CAVE_ROCK,
				false, DynamicBiomeFilter.overworld());
	}

	/** Hanging from stone cave ceilings between minY and maxY (full-cube blocks only). */
	public static DynamicPlantPatch caveCeiling(int minY, int maxY, float patchesPerChunk, int tries, int spread) {
		return new DynamicPlantPatch(DynamicNaturalPlacement.CAVE_CEILING, patchesPerChunk, tries, spread, minY, maxY,
				CAVE_ROCK, false, DynamicBiomeFilter.overworld());
	}

	public DynamicPlantPatch withOn(String... value) {
		return new DynamicPlantPatch(placement, patchesPerChunk, tries, spread, minY, maxY, List.of(value), randomStage, where);
	}

	public DynamicPlantPatch withHeight(int min, int max) {
		return new DynamicPlantPatch(placement, patchesPerChunk, tries, spread, min, max, on, randomStage, where);
	}

	public DynamicPlantPatch withRandomStage() {
		return new DynamicPlantPatch(placement, patchesPerChunk, tries, spread, minY, maxY, on, true, where);
	}

	public DynamicPlantPatch withBiomes(DynamicBiomeFilter value) {
		return new DynamicPlantPatch(placement, patchesPerChunk, tries, spread, minY, maxY, on, randomStage, value);
	}

	/** Upper bound on blocks a patch rule adds to an average chunk. */
	public float blocksPerChunk() {
		return patchesPerChunk * tries;
	}
}
