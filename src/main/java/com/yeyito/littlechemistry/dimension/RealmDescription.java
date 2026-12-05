package com.yeyito.littlechemistry.dimension;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Plain lines describing a realm, for the AI's view of existing content. */
public final class RealmDescription {
	private RealmDescription() {
	}

	public static List<String> lines(String contentName, DynamicDimensionSpec spec) {
		List<String> lines = new ArrayList<>();
		DynamicRealmTerrain terrain = spec.terrain();
		DynamicRealmSky sky = spec.sky();
		lines.add(String.format(Locale.ROOT, "realm little_chemistry:%s: %s terrain of %s, fluid %s at y %d, %s, %s, gravity x%s",
				contentName, terrain.style().name().toLowerCase(Locale.ROOT), terrain.stone(), terrain.fluid(),
				terrain.effectiveSeaLevel(), sky.skylight() ? "open sky" : "enclosed",
				sky.fixedTime() >= 0 ? "time fixed at " + sky.fixedTime() : "day " + sky.dayMinutes() + " min", spec.gravity()));
		for (DynamicRealmBiome biome : spec.biomes()) {
			lines.add(String.format(Locale.ROOT, "biome %s (weight %d): %s over %s, sky #%06x fog #%06x%s", biome.id(),
					biome.weight(), biome.top(), biome.filler(), biome.skyColor(), biome.fogColor(),
					biome.particle() == null ? "" : ", " + biome.particle()));
		}
		for (DynamicRealmMob mob : spec.mobs()) lines.add("spawns " + mob.entity() + " (weight " + mob.weight() + ")");
		if (spec.portal() != null) {
			lines.add("portal: frame " + spec.portal().frame() + " lit with " + spec.portal().activation());
		}
		return lines;
	}
}
