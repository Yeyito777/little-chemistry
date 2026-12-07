package com.yeyito.littlechemistry.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Client-side brightness animation of a plain block state's textures (see {@link DynamicPlainBlock}): the textures are
 * redrawn in the block atlas each client tick, blended between their own pixels and a dark version, so any number of
 * placed blocks flicker for the cost of a few texture writes, with no re-meshing and no relighting. Real light
 * (the state's {@code light}) stays constant; switching states changes it.
 *
 * <p>Blocks pick one of {@code groups} independent phases by position; blocks inside one {@code region}-sized cube
 * share a phase, so a room's lights can fail together ({@code region} 1 = every block on its own). One group makes
 * every placed block flicker in sync.</p>
 */
public record DynamicPlainFlicker(Pattern pattern, float speed, int groups, int region, float minBrightness,
		String darkState, List<String> textures) {
	public static final int MAX_GROUPS = 8;
	public static final int MAX_REGION = 64;

	/** The shape of the brightness over time. */
	public enum Pattern {
		/** Mostly on with short random drop-outs, like a fluorescent tube. */
		FLICKER,
		/** Fast shallow jitter, like a humming ballast. */
		BUZZ,
		/** Mostly dark with sputtering bursts, like a failing tube. */
		DYING,
		/** Hard on/off at an even rate. */
		STROBE,
		/** Smooth breathing. */
		PULSE;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Pattern parse(String value) {
			for (Pattern pattern : values()) if (pattern.serializedName().equals(value)) return pattern;
			throw new IllegalArgumentException("Unknown plain block flicker pattern '" + value
					+ "' (flicker, buzz, dying, strobe, pulse)");
		}
	}

	public DynamicPlainFlicker {
		if (pattern == null) pattern = Pattern.FLICKER;
		if (darkState != null && darkState.isBlank()) darkState = null;
		textures = textures == null ? List.of() : List.copyOf(textures);
		if (!(speed >= 0.1F && speed <= 10.0F)) {
			ValidationProblems.report("Plain block flicker speed must be 0.1-10 (1 = normal), got " + speed);
		}
		if (groups < 1 || groups > MAX_GROUPS) {
			ValidationProblems.report("Plain block flicker groups must be 1-" + MAX_GROUPS + " (1 = every block in sync), got "
					+ groups);
		}
		if (region < 1 || region > MAX_REGION) {
			ValidationProblems.report("Plain block flicker region must be 1-" + MAX_REGION + " blocks, got " + region);
		}
		if (!(minBrightness >= 0.0F && minBrightness <= 1.0F)) {
			ValidationProblems.report("Plain block flicker minBrightness must be 0-1, got " + minBrightness);
		}
	}

	/** A pattern at normal speed in 4 independent phases, each block on its own, dimming to black. */
	public static DynamicPlainFlicker of(Pattern pattern) {
		return new DynamicPlainFlicker(pattern, 1.0F, 4, 1, 0.0F, null, List.of());
	}

	public DynamicPlainFlicker withSpeed(float value) {
		return new DynamicPlainFlicker(pattern, value, groups, region, minBrightness, darkState, textures);
	}

	/** {@code count} independent phases (1 = every placed block in sync). */
	public DynamicPlainFlicker withGroups(int count) {
		return new DynamicPlainFlicker(pattern, speed, count, region, minBrightness, darkState, textures);
	}

	/** Blocks in the same {@code blocks}-sized cube of the world share one phase (a room's lights fail together). */
	public DynamicPlainFlicker withRegion(int blocks) {
		return new DynamicPlainFlicker(pattern, speed, groups, blocks, minBrightness, darkState, textures);
	}

	/** The darkest the flickering textures get, 0 (black or the dark state's art) to 1. */
	public DynamicPlainFlicker withMinBrightness(float value) {
		return new DynamicPlainFlicker(pattern, speed, groups, region, value, darkState, textures);
	}

	/**
	 * Dims toward another state's art (e.g. "off") instead of black; only textures that differ between the two states
	 * flicker, so a lamp's housing stays put while its panel flickers.
	 */
	public DynamicPlainFlicker towards(String state) {
		return new DynamicPlainFlicker(pattern, speed, groups, region, minBrightness, state, textures);
	}

	/** Only these base texture ids flicker (default: those that differ from the dark state, else all). */
	public DynamicPlainFlicker onlyTextures(String... ids) {
		return new DynamicPlainFlicker(pattern, speed, groups, region, minBrightness, darkState, List.of(ids));
	}

	/** Phase group of a block at a position (stable, spread over the groups). */
	public int group(int x, int y, int z) {
		if (groups <= 1) return 0;
		int cx = Math.floorDiv(x, region);
		int cy = Math.floorDiv(y, region);
		int cz = Math.floorDiv(z, region);
		long hash = cx * 0x9E3779B97F4A7C15L ^ cy * 0xC2B2AE3D27D4EB4FL ^ cz * 0x165667B19E3779F9L;
		hash ^= hash >>> 31;
		hash *= 0xBF58476D1CE4E5B9L;
		hash ^= hash >>> 29;
		return (int) Math.floorMod(hash, (long) groups);
	}

	/** Brightness 0..1 (before {@code minBrightness}) of phase {@code group} at client tick {@code ticks}. */
	public float intensity(double ticks, int group) {
		double t = ticks * speed;
		float raw = switch (pattern) {
			case FLICKER -> flicker(t, group);
			case BUZZ -> buzz(t, group);
			case DYING -> dying(t, group);
			case STROBE -> ((long) Math.floor(t / 10.0 + group * 0.37)) % 2 == 0 ? 1.0F : 0.0F;
			case PULSE -> (float) (0.5 + 0.5 * Math.cos((t / 40.0 + group / (double) Math.max(1, groups)) * Math.PI * 2));
		};
		return minBrightness + (1.0F - minBrightness) * Math.clamp(raw, 0.0F, 1.0F);
	}

	/** On, with a burst of 1-4 short drop-outs in about one of every five 2-second windows. */
	private static float flicker(double t, int group) {
		long window = (long) Math.floor(t / 40.0);
		double within = t - window * 40.0;
		double roll = noise(group, window, 1);
		if (roll > 0.22) return 1.0F;
		double start = noise(group, window, 2) * 24.0;
		int drops = 1 + (int) (noise(group, window, 3) * 4);
		for (int drop = 0; drop < drops; drop++) {
			double at = start + drop * (2.0 + noise(group, window, 10 + drop) * 3.0);
			double length = 0.8 + noise(group, window, 20 + drop) * 2.2;
			if (within >= at && within < at + length) return (float) (noise(group, window, 30 + drop) * 0.25);
		}
		return 1.0F;
	}

	private static float buzz(double t, int group) {
		long step = (long) Math.floor(t);
		return (float) (0.82 + 0.18 * noise(group, step, 4));
	}

	/** Mostly dark; every second or so it may sputter on for a few ticks. */
	private static float dying(double t, int group) {
		long window = (long) Math.floor(t / 16.0);
		double within = t - window * 16.0;
		if (noise(group, window, 5) > 0.45) return 0.05F;
		double start = noise(group, window, 6) * 8.0;
		double length = 1.0 + noise(group, window, 7) * 6.0;
		if (within < start || within >= start + length) return 0.05F;
		long step = (long) Math.floor(t);
		return noise(group, step, 8) < 0.3 ? 0.2F : 1.0F;
	}

	/** Deterministic 0..1 noise of (group, step, salt). */
	static double noise(int group, long step, int salt) {
		long hash = step * 0x9E3779B97F4A7C15L + group * 0xD1B54A32D192ED03L + salt * 0x94D049BB133111EBL;
		hash ^= hash >>> 30;
		hash *= 0xBF58476D1CE4E5B9L;
		hash ^= hash >>> 27;
		hash *= 0x94D049BB133111EBL;
		hash ^= hash >>> 31;
		return (hash >>> 11) * 0x1.0p-53;
	}

	/** {@code on} at brightness {@code amount}: blended toward {@code dark}, or its colour scaled toward black. */
	public static int[] blend(int[] on, int @Nullable [] dark, float amount) {
		int[] result = new int[on.length];
		for (int index = 0; index < on.length; index++) {
			int a = on[index];
			if (dark == null) {
				int r = Math.round((a >> 16 & 0xFF) * amount);
				int g = Math.round((a >> 8 & 0xFF) * amount);
				int b = Math.round((a & 0xFF) * amount);
				result[index] = a & 0xFF000000 | r << 16 | g << 8 | b;
			} else {
				int d = dark[index];
				result[index] = mix(d >>> 24, a >>> 24, amount) << 24 | mix(d >> 16 & 0xFF, a >> 16 & 0xFF, amount) << 16
						| mix(d >> 8 & 0xFF, a >> 8 & 0xFF, amount) << 8 | mix(d & 0xFF, a & 0xFF, amount);
			}
		}
		return result;
	}

	private static int mix(int from, int to, float amount) {
		return Math.round(from + (to - from) * amount);
	}

	JsonObject encode() {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("pattern", pattern.serializedName());
		encoded.addProperty("speed", speed);
		encoded.addProperty("groups", groups);
		encoded.addProperty("region", region);
		encoded.addProperty("minBrightness", minBrightness);
		if (darkState != null) encoded.addProperty("darkState", darkState);
		if (!textures.isEmpty()) {
			JsonArray ids = new JsonArray();
			textures.forEach(ids::add);
			encoded.add("textures", ids);
		}
		return encoded;
	}

	static DynamicPlainFlicker decode(JsonObject encoded) {
		List<String> ids = new ArrayList<>();
		if (encoded.get("textures") instanceof JsonArray array) for (JsonElement id : array) ids.add(id.getAsString());
		return new DynamicPlainFlicker(Pattern.parse(encoded.get("pattern").getAsString()),
				encoded.has("speed") ? encoded.get("speed").getAsFloat() : 1.0F,
				encoded.has("groups") ? encoded.get("groups").getAsInt() : 4,
				encoded.has("region") ? encoded.get("region").getAsInt() : 1,
				encoded.has("minBrightness") ? encoded.get("minBrightness").getAsFloat() : 0.0F,
				encoded.has("darkState") ? encoded.get("darkState").getAsString() : null, ids);
	}
}
