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
		lines.addAll(travel(spec));
		return lines;
	}

	/** The realm's arrival, rules, and links in plain words (empty when all are defaults). */
	public static List<String> travel(DynamicDimensionSpec spec) {
		List<String> lines = new ArrayList<>();
		if (!spec.arrival().equals(DynamicRealmArrival.safe())) lines.add("arrival: " + arrival(spec.arrival()));
		if (!spec.rules().isVanilla()) lines.add("rules: " + RealmJson.encodeRules(spec.rules()));
		for (RealmLink link : spec.links()) {
			lines.add(String.format(Locale.ROOT, "link %s: %s -> %s by %s, arriving %s%s%s", link.id(), link.from(), link.to(),
					exit(link.exit()), arrival(link.arrival()),
					link.twoWay() ? "; back by " + (link.backExit() == null ? (link.exit().portal() != null ? "a return portal"
							: "code only") : exit(link.backExit())) + ", arriving " + arrival(link.backArrival()) : "",
					link.condition().equals(RealmCondition.ALWAYS) ? "" : "; when " + RealmJson.encodeCondition(link.condition())));
		}
		return lines;
	}

	private static String exit(RealmExit exit) {
		String kind = exit.kind().serialized();
		String where = switch (exit.kind()) {
			case ENTER, TOUCH, USE -> String.format(Locale.ROOT, " box %d,%d,%d..%d,%d,%d", exit.x1(), exit.y1(), exit.z1(),
					exit.x2(), exit.y2(), exit.z2());
			case BELOW, ABOVE -> " y " + exit.y();
			case PORTAL -> " (frame " + exit.portal().frame() + ", lit with " + exit.portal().activation() + ")";
			default -> "";
		};
		String dwell = exit.ticks() > 0 ? (exit.kind() == RealmExit.Kind.TIMER ? " after " : " held ") + exit.ticks() + " ticks" : "";
		return kind + where + dwell;
	}

	private static String arrival(DynamicRealmArrival arrival) {
		return RealmJson.encodeArrival(arrival).toString();
	}
}
