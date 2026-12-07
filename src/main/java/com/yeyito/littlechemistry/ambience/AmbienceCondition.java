package com.yeyito.littlechemistry.ambience;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * When a bed layer is heard or a stinger may fire, judged on the listening player's client. Every test is optional
 * (its neutral value switches it off) and all set tests must hold. Start from {@link #ALWAYS} and chain.
 *
 * @param minLight    0-15 lowest light at the player's eyes (block or sky light, whichever is brighter), -1 off
 * @param maxLight    0-15 highest light at the eyes ({@code dark(4)}: only in darkness), -1 off
 * @param minY        lowest eye y, {@link #NO_MIN_Y} off
 * @param maxY        highest eye y, {@link #NO_MAX_Y} off
 * @param alone       no other player within this many blocks (1-256), 0 off
 * @param motion      ANY, MOVING (walking/flying), or STILL (standing still for {@code stillSeconds})
 * @param stillSeconds seconds the player must have stood still for STILL (0-600)
 * @param minSeconds  seconds since entering this dimension, at least (0-86400)
 * @param maxSeconds  seconds since entering, at most; 0 off
 * @param biomes      biome ids where it applies: a realm biome's own id ({@code geode_halls}) or a full biome id
 *                    ({@code minecraft:deep_dark}); empty = everywhere
 * @param near        block ids, {@code #tags}, or {@code content:<name>} of which one must be within {@code nearRadius}
 * @param nearRadius  1-16 blocks for {@code near}
 * @param sky         ANY, OPEN (sky visible straight up), or COVERED (a roof overhead)
 * @param fromTime    day-time window start 0-23999 (wraps past midnight), -1 off
 * @param toTime      day-time window end 0-23999
 * @param value       a named value that behavior or a host mod sets per player ({@link Atmospheres#setValue}), or null
 * @param valueMin    lowest value for {@code value}
 * @param valueMax    highest value for {@code value}
 */
public record AmbienceCondition(int minLight, int maxLight, int minY, int maxY, float alone, Motion motion,
		float stillSeconds, float minSeconds, float maxSeconds, List<String> biomes, List<String> near, int nearRadius,
		Sky sky, int fromTime, int toTime, @Nullable String value, float valueMin, float valueMax) {
	public static final int NO_MIN_Y = -4096;
	public static final int NO_MAX_Y = 4096;
	public static final int MAX_NEAR_RADIUS = 16;
	public static final AmbienceCondition ALWAYS = new AmbienceCondition(-1, -1, NO_MIN_Y, NO_MAX_Y, 0, Motion.ANY, 0,
			0, 0, List.of(), List.of(), 0, Sky.ANY, -1, -1, null, 0, 0);

	public enum Motion { ANY, MOVING, STILL }

	public enum Sky { ANY, OPEN, COVERED }

	/** What the condition needs to know about the listener; the client and the preview each supply one. */
	public interface Probe {
		int light();

		double eyeY();

		/** Distance to the nearest other player in this dimension, or +infinity. */
		double nearestPlayer();

		boolean moving();

		float stillSeconds();

		float secondsInDimension();

		/** Whether the biome at the player is one of these (realm biome ids or full ids). */
		boolean inBiome(List<String> biomes);

		boolean near(List<String> blocks, int radius);

		boolean skyVisible();

		long dayTime();

		float value(String key);
	}

	public AmbienceCondition {
		if (minLight < -1 || minLight > 15) ValidationProblems.report("condition minLight must be 0-15 or -1");
		if (maxLight < -1 || maxLight > 15) ValidationProblems.report("condition maxLight must be 0-15 or -1");
		if (minY > maxY) ValidationProblems.report("condition minY must be at most maxY");
		alone = AmbienceText.range(alone, 0, 256, "condition alone radius");
		if (motion == null) motion = Motion.ANY;
		stillSeconds = AmbienceText.range(stillSeconds, 0, 600, "condition stillSeconds");
		minSeconds = AmbienceText.range(minSeconds, 0, 86400, "condition minSeconds");
		maxSeconds = AmbienceText.range(maxSeconds, 0, 86400, "condition maxSeconds");
		if (maxSeconds > 0 && maxSeconds < minSeconds) ValidationProblems.report("condition maxSeconds is below minSeconds");
		List<String> biomeList = new ArrayList<>();
		for (String biome : biomes == null ? List.<String>of() : biomes) {
			String value1 = biome == null ? "" : biome.strip().toLowerCase(java.util.Locale.ROOT);
			if (!value1.matches("[a-z0-9_]{1,32}|[a-z0-9_.-]+:[a-z0-9_./-]+")) {
				ValidationProblems.report("condition biome must be a realm biome id or a namespaced biome id: " + biome);
				continue;
			}
			biomeList.add(value1);
		}
		biomes = List.copyOf(biomeList);
		List<String> nearList = new ArrayList<>();
		for (String block : near == null ? List.<String>of() : near) nearList.add(AmbienceText.block(block, "condition near"));
		near = List.copyOf(nearList);
		if (near.size() > 8) ValidationProblems.report("condition near lists at most 8 blocks");
		if (!near.isEmpty() && (nearRadius < 1 || nearRadius > MAX_NEAR_RADIUS)) {
			ValidationProblems.report("condition nearRadius must be 1-" + MAX_NEAR_RADIUS);
		}
		if (sky == null) sky = Sky.ANY;
		if (fromTime < -1 || fromTime >= 24000 || toTime < -1 || toTime >= 24000 || (fromTime < 0) != (toTime < 0)) {
			ValidationProblems.report("condition time window must be two day times 0-23999 (or both -1)");
		}
		if (value != null && value.isBlank()) value = null;
		if (value != null && !value.matches("[a-z0-9_.:-]{1,48}")) {
			ValidationProblems.report("condition value key must be 1-48 of a-z 0-9 _ . : -: " + value);
		}
		if (value != null && valueMin > valueMax) ValidationProblems.report("condition valueMin is above valueMax");
	}

	public boolean always() {
		return equals(ALWAYS);
	}

	/** Whether every set test holds for the listener. */
	public boolean test(Probe probe) {
		if (minLight >= 0 || maxLight >= 0) {
			int light = probe.light();
			if (minLight >= 0 && light < minLight) return false;
			if (maxLight >= 0 && light > maxLight) return false;
		}
		if (minY != NO_MIN_Y || maxY != NO_MAX_Y) {
			double y = probe.eyeY();
			if (y < minY || y > maxY) return false;
		}
		if (alone > 0 && probe.nearestPlayer() <= alone) return false;
		switch (motion) {
			case MOVING -> {
				if (!probe.moving()) return false;
			}
			case STILL -> {
				if (probe.moving() || probe.stillSeconds() < stillSeconds) return false;
			}
			case ANY -> {
			}
		}
		if (minSeconds > 0 || maxSeconds > 0) {
			float seconds = probe.secondsInDimension();
			if (seconds < minSeconds) return false;
			if (maxSeconds > 0 && seconds > maxSeconds) return false;
		}
		if (sky != Sky.ANY && probe.skyVisible() != (sky == Sky.OPEN)) return false;
		if (fromTime >= 0) {
			long time = Math.floorMod(probe.dayTime(), 24000L);
			boolean inside = fromTime <= toTime ? time >= fromTime && time <= toTime : time >= fromTime || time <= toTime;
			if (!inside) return false;
		}
		if (value != null) {
			float current = probe.value(value);
			if (current < valueMin || current > valueMax) return false;
		}
		if (!biomes.isEmpty() && !probe.inBiome(biomes)) return false;
		return near.isEmpty() || probe.near(near, nearRadius);
	}

	/** Light at the eyes at most {@code level} (0-15): darkness. */
	public AmbienceCondition dark(int level) {
		return new AmbienceCondition(minLight, level, minY, maxY, alone, motion, stillSeconds, minSeconds, maxSeconds,
				biomes, near, nearRadius, sky, fromTime, toTime, value, valueMin, valueMax);
	}

	/** Light at the eyes at least {@code level} (0-15). */
	public AmbienceCondition lit(int level) {
		return new AmbienceCondition(level, maxLight, minY, maxY, alone, motion, stillSeconds, minSeconds, maxSeconds,
				biomes, near, nearRadius, sky, fromTime, toTime, value, valueMin, valueMax);
	}

	/** Eye height between {@code min} and {@code max}. */
	public AmbienceCondition y(int min, int max) {
		return new AmbienceCondition(minLight, maxLight, min, max, alone, motion, stillSeconds, minSeconds, maxSeconds,
				biomes, near, nearRadius, sky, fromTime, toTime, value, valueMin, valueMax);
	}

	/** No other player within {@code radius} blocks. */
	public AmbienceCondition alone(float radius) {
		return new AmbienceCondition(minLight, maxLight, minY, maxY, radius, motion, stillSeconds, minSeconds, maxSeconds,
				biomes, near, nearRadius, sky, fromTime, toTime, value, valueMin, valueMax);
	}

	public AmbienceCondition moving() {
		return new AmbienceCondition(minLight, maxLight, minY, maxY, alone, Motion.MOVING, 0, minSeconds, maxSeconds,
				biomes, near, nearRadius, sky, fromTime, toTime, value, valueMin, valueMax);
	}

	/** Standing still for at least {@code seconds}. */
	public AmbienceCondition still(float seconds) {
		return new AmbienceCondition(minLight, maxLight, minY, maxY, alone, Motion.STILL, seconds, minSeconds, maxSeconds,
				biomes, near, nearRadius, sky, fromTime, toTime, value, valueMin, valueMax);
	}

	/** At least {@code seconds} after entering the dimension. */
	public AmbienceCondition after(float seconds) {
		return new AmbienceCondition(minLight, maxLight, minY, maxY, alone, motion, stillSeconds, seconds, maxSeconds,
				biomes, near, nearRadius, sky, fromTime, toTime, value, valueMin, valueMax);
	}

	/** At most {@code seconds} after entering the dimension. */
	public AmbienceCondition before(float seconds) {
		return new AmbienceCondition(minLight, maxLight, minY, maxY, alone, motion, stillSeconds, minSeconds, seconds,
				biomes, near, nearRadius, sky, fromTime, toTime, value, valueMin, valueMax);
	}

	public AmbienceCondition inBiome(String... ids) {
		return new AmbienceCondition(minLight, maxLight, minY, maxY, alone, motion, stillSeconds, minSeconds, maxSeconds,
				List.of(ids), near, nearRadius, sky, fromTime, toTime, value, valueMin, valueMax);
	}

	/** One of these blocks (ids, #tags, content:&lt;name&gt;) within {@code radius} (1-16) blocks. */
	public AmbienceCondition near(int radius, String... blocks) {
		return new AmbienceCondition(minLight, maxLight, minY, maxY, alone, motion, stillSeconds, minSeconds, maxSeconds,
				biomes, List.of(blocks), radius, sky, fromTime, toTime, value, valueMin, valueMax);
	}

	public AmbienceCondition openSky() {
		return new AmbienceCondition(minLight, maxLight, minY, maxY, alone, motion, stillSeconds, minSeconds, maxSeconds,
				biomes, near, nearRadius, Sky.OPEN, fromTime, toTime, value, valueMin, valueMax);
	}

	public AmbienceCondition covered() {
		return new AmbienceCondition(minLight, maxLight, minY, maxY, alone, motion, stillSeconds, minSeconds, maxSeconds,
				biomes, near, nearRadius, Sky.COVERED, fromTime, toTime, value, valueMin, valueMax);
	}

	/** Day time between {@code from} and {@code to} (0-23999; 13000-23000 is night; wraps). */
	public AmbienceCondition time(int from, int to) {
		return new AmbienceCondition(minLight, maxLight, minY, maxY, alone, motion, stillSeconds, minSeconds, maxSeconds,
				biomes, near, nearRadius, sky, from, to, value, valueMin, valueMax);
	}

	/** A per-player value set by behavior/host code ({@link Atmospheres#setValue}) between {@code min} and {@code max}. */
	public AmbienceCondition value(String key, float min, float max) {
		return new AmbienceCondition(minLight, maxLight, minY, maxY, alone, motion, stillSeconds, minSeconds, maxSeconds,
				biomes, near, nearRadius, sky, fromTime, toTime, key, min, max);
	}

	/** Plain words for previews and listings. */
	public String describe() {
		if (always()) return "always";
		List<String> parts = new ArrayList<>();
		if (maxLight >= 0) parts.add("light<=" + maxLight);
		if (minLight >= 0) parts.add("light>=" + minLight);
		if (minY != NO_MIN_Y || maxY != NO_MAX_Y) {
			parts.add("y " + (minY == NO_MIN_Y ? "..." : minY) + ".." + (maxY == NO_MAX_Y ? "..." : maxY));
		}
		if (alone > 0) parts.add("alone within " + AmbienceText.fmt(alone));
		if (motion == Motion.MOVING) parts.add("moving");
		if (motion == Motion.STILL) parts.add("still " + AmbienceText.fmt(stillSeconds) + "s");
		if (minSeconds > 0) parts.add(">= " + AmbienceText.fmt(minSeconds) + "s in dimension");
		if (maxSeconds > 0) parts.add("<= " + AmbienceText.fmt(maxSeconds) + "s in dimension");
		if (!biomes.isEmpty()) parts.add("biome " + String.join("|", biomes));
		if (!near.isEmpty()) parts.add("near " + String.join("|", near) + " within " + nearRadius);
		if (sky != Sky.ANY) parts.add(sky == Sky.OPEN ? "open sky" : "covered");
		if (fromTime >= 0) parts.add("time " + fromTime + ".." + toTime);
		if (value != null) parts.add(value + " in " + AmbienceText.fmt(valueMin) + ".." + AmbienceText.fmt(valueMax));
		return String.join(", ", parts);
	}
}
