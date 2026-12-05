package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.ValidationProblems;

/**
 * Natural spawning of a generated entity around players, like vanilla mobs: a light, time, height, and biome test at a
 * random spot 24-64 blocks from a player, then a group. Naturally spawned ones despawn when every player is far away.
 *
 * @param placement SURFACE (on the ground under open sky), CAVE (on the ground with no sky above), WATER (inside
 *                  water), AIR (in open air above the ground; flying entities)
 * @param weight    relative chance among naturally spawning generated entities (1-100; vanilla cow 8, zombie 95)
 * @param minGroup  smallest group (1-8)
 * @param maxGroup  largest group (minGroup-8)
 * @param minLight  darkest light level allowed at the spot (0-15)
 * @param maxLight  brightest (minLight-15); monsters use 0-0 like vanilla, animals 9-15
 * @param time      ANY, DAY, or NIGHT
 * @param minY      lowest y
 * @param maxY      highest y
 * @param maxNearby at most this many naturally spawned ones of this entity within 64 blocks of the spot (1-16)
 * @param where     dimensions and biomes
 */
public record DynamicMobSpawn(DynamicSpawnPlacement placement, int weight, int minGroup, int maxGroup, int minLight,
		int maxLight, DynamicSpawnTime time, int minY, int maxY, int maxNearby, DynamicBiomeFilter where) {
	public DynamicMobSpawn {
		if (placement == null) placement = DynamicSpawnPlacement.SURFACE;
		if (time == null) time = DynamicSpawnTime.ANY;
		where = where == null ? DynamicBiomeFilter.overworld() : where;
		if (weight < 1 || weight > 100) ValidationProblems.report("Spawn weight must be 1-100");
		if (minGroup < 1 || maxGroup > 8 || minGroup > maxGroup) ValidationProblems.report("Spawn groups must satisfy 1 <= min <= max <= 8");
		if (minLight < 0 || maxLight > 15 || minLight > maxLight) ValidationProblems.report("Spawn light must satisfy 0 <= min <= max <= 15");
		if (minY < -64 || maxY > 320 || minY >= maxY) ValidationProblems.report("Spawn minY..maxY must lie in -64..320 with minY < maxY");
		if (maxNearby < 1 || maxNearby > 16) ValidationProblems.report("Spawn maxNearby must be 1-16");
	}

	/** Animals: surface, light 9-15, any time. */
	public static DynamicMobSpawn creature(int weight, int minGroup, int maxGroup) {
		return new DynamicMobSpawn(DynamicSpawnPlacement.SURFACE, weight, minGroup, maxGroup, 9, 15, DynamicSpawnTime.ANY,
				-64, 320, 4, DynamicBiomeFilter.overworld());
	}

	/** Monsters: surface or caves in darkness (light 0). */
	public static DynamicMobSpawn monster(int weight, int minGroup, int maxGroup) {
		return new DynamicMobSpawn(DynamicSpawnPlacement.SURFACE, weight, minGroup, maxGroup, 0, 0, DynamicSpawnTime.NIGHT,
				-64, 320, 6, DynamicBiomeFilter.overworld());
	}

	/** Underground, light 0-7. */
	public static DynamicMobSpawn cave(int weight, int minGroup, int maxGroup) {
		return new DynamicMobSpawn(DynamicSpawnPlacement.CAVE, weight, minGroup, maxGroup, 0, 7, DynamicSpawnTime.ANY,
				-64, 50, 4, DynamicBiomeFilter.overworld());
	}

	/** In water. */
	public static DynamicMobSpawn water(int weight, int minGroup, int maxGroup) {
		return new DynamicMobSpawn(DynamicSpawnPlacement.WATER, weight, minGroup, maxGroup, 0, 15, DynamicSpawnTime.ANY,
				-64, 320, 6, DynamicBiomeFilter.overworld());
	}

	/** Flying: open air 2-12 blocks above the surface. */
	public static DynamicMobSpawn air(int weight, int minGroup, int maxGroup) {
		return new DynamicMobSpawn(DynamicSpawnPlacement.AIR, weight, minGroup, maxGroup, 0, 15, DynamicSpawnTime.ANY,
				-64, 320, 4, DynamicBiomeFilter.overworld());
	}

	public DynamicMobSpawn withPlacement(DynamicSpawnPlacement value) {
		return new DynamicMobSpawn(value, weight, minGroup, maxGroup, minLight, maxLight, time, minY, maxY, maxNearby, where);
	}

	public DynamicMobSpawn withLight(int min, int max) {
		return new DynamicMobSpawn(placement, weight, minGroup, maxGroup, min, max, time, minY, maxY, maxNearby, where);
	}

	public DynamicMobSpawn withTime(DynamicSpawnTime value) {
		return new DynamicMobSpawn(placement, weight, minGroup, maxGroup, minLight, maxLight, value, minY, maxY, maxNearby, where);
	}

	public DynamicMobSpawn withHeight(int min, int max) {
		return new DynamicMobSpawn(placement, weight, minGroup, maxGroup, minLight, maxLight, time, min, max, maxNearby, where);
	}

	public DynamicMobSpawn withMaxNearby(int value) {
		return new DynamicMobSpawn(placement, weight, minGroup, maxGroup, minLight, maxLight, time, minY, maxY, value, where);
	}

	public DynamicMobSpawn withBiomes(DynamicBiomeFilter value) {
		return new DynamicMobSpawn(placement, weight, minGroup, maxGroup, minLight, maxLight, time, minY, maxY, maxNearby, value);
	}
}
