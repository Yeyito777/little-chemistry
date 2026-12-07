package com.yeyito.littlechemistry.levelgen;

/**
 * Pure, deterministic randomness for level generators: every value is a function of the seed, a salt (pick a different
 * one per use), and coordinates, so any chunk can ask about any position (its neighbours' too) and always gets the same
 * answer. Thread-safe and allocation-free.
 */
public final class LevelNoise {
	private LevelNoise() {
	}

	// ---- hashing

	/** A well-mixed 64-bit hash of (seed, salt, x, z). */
	public static long hash(long seed, int salt, int x, int z) {
		return mix(seed ^ mix(salt * 0x9E3779B97F4A7C15L ^ mix(((long) x << 32) ^ (z & 0xFFFFFFFFL))));
	}

	/** A well-mixed 64-bit hash of (seed, salt, x, y, z). */
	public static long hash(long seed, int salt, int x, int y, int z) {
		return mix(hash(seed, salt, x, z) ^ (y * 0xC2B2AE3D27D4EB4FL));
	}

	/** SplitMix64 finaliser. */
	public static long mix(long value) {
		value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
		value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
		return value ^ (value >>> 31);
	}

	/** A hash as a double in [0, 1). */
	public static double unit(long hash) {
		return (hash >>> 11) * 0x1.0p-53;
	}

	/** Uniform in [0, 1) at (x, z). */
	public static double random(long seed, int salt, int x, int z) {
		return unit(hash(seed, salt, x, z));
	}

	/** Uniform in [0, 1) at (x, y, z). */
	public static double random(long seed, int salt, int x, int y, int z) {
		return unit(hash(seed, salt, x, y, z));
	}

	/** True with probability {@code chance} at (x, z). */
	public static boolean chance(long seed, int salt, int x, int z, double chance) {
		return random(seed, salt, x, z) < chance;
	}

	/** An int in [min, max] (inclusive) at (x, z). */
	public static int range(long seed, int salt, int x, int z, int min, int max) {
		if (max <= min) return min;
		return min + (int) Long.remainderUnsigned(hash(seed, salt, x, z), (long) max - min + 1);
	}

	/** One of {@code options} at (x, z). */
	@SafeVarargs
	public static <T> T pick(long seed, int salt, int x, int z, T... options) {
		return options[(int) Long.remainderUnsigned(hash(seed, salt, x, z), options.length)];
	}

	/** An index weighted by {@code weights} at (x, z). */
	public static int weighted(long seed, int salt, int x, int z, int... weights) {
		long total = 0;
		for (int weight : weights) total += Math.max(0, weight);
		if (total <= 0) return 0;
		long draw = Long.remainderUnsigned(hash(seed, salt, x, z), total);
		for (int index = 0; index < weights.length; index++) {
			draw -= Math.max(0, weights[index]);
			if (draw < 0) return index;
		}
		return weights.length - 1;
	}

	// ---- smooth noise

	/** Smooth value noise in [0, 1] on a lattice of {@code cell} blocks (bilinear, smoothstepped). */
	public static double value(long seed, int salt, double x, double z, double cell) {
		double fx = x / cell;
		double fz = z / cell;
		int x0 = (int) Math.floor(fx);
		int z0 = (int) Math.floor(fz);
		double tx = smooth(fx - x0);
		double tz = smooth(fz - z0);
		double a = random(seed, salt, x0, z0);
		double b = random(seed, salt, x0 + 1, z0);
		double c = random(seed, salt, x0, z0 + 1);
		double d = random(seed, salt, x0 + 1, z0 + 1);
		return lerp(tz, lerp(tx, a, b), lerp(tx, c, d));
	}

	/** Smooth value noise in [0, 1] in 3D on a lattice of {@code cell} blocks. */
	public static double value(long seed, int salt, double x, double y, double z, double cell) {
		double fx = x / cell, fy = y / cell, fz = z / cell;
		int x0 = (int) Math.floor(fx), y0 = (int) Math.floor(fy), z0 = (int) Math.floor(fz);
		double tx = smooth(fx - x0), ty = smooth(fy - y0), tz = smooth(fz - z0);
		double c000 = random(seed, salt, x0, y0, z0), c100 = random(seed, salt, x0 + 1, y0, z0);
		double c010 = random(seed, salt, x0, y0 + 1, z0), c110 = random(seed, salt, x0 + 1, y0 + 1, z0);
		double c001 = random(seed, salt, x0, y0, z0 + 1), c101 = random(seed, salt, x0 + 1, y0, z0 + 1);
		double c011 = random(seed, salt, x0, y0 + 1, z0 + 1), c111 = random(seed, salt, x0 + 1, y0 + 1, z0 + 1);
		return lerp(tz, lerp(ty, lerp(tx, c000, c100), lerp(tx, c010, c110)),
				lerp(ty, lerp(tx, c001, c101), lerp(tx, c011, c111)));
	}

	/** Gradient (Perlin) noise in about [-1, 1] with features {@code cell} blocks apart. */
	public static double perlin(long seed, int salt, double x, double z, double cell) {
		double fx = x / cell;
		double fz = z / cell;
		int x0 = (int) Math.floor(fx);
		int z0 = (int) Math.floor(fz);
		double dx = fx - x0;
		double dz = fz - z0;
		double a = gradient(seed, salt, x0, z0, dx, dz);
		double b = gradient(seed, salt, x0 + 1, z0, dx - 1, dz);
		double c = gradient(seed, salt, x0, z0 + 1, dx, dz - 1);
		double d = gradient(seed, salt, x0 + 1, z0 + 1, dx - 1, dz - 1);
		double tx = fade(dx);
		double tz = fade(dz);
		return lerp(tz, lerp(tx, a, b), lerp(tx, c, d)) * 1.4142;
	}

	/** Fractal Perlin noise: {@code octaves} layers, each half the size and amplitude; about [-1, 1]. */
	public static double fbm(long seed, int salt, double x, double z, double cell, int octaves) {
		double sum = 0;
		double amplitude = 1;
		double norm = 0;
		for (int octave = 0; octave < Math.max(1, Math.min(octaves, 12)); octave++) {
			sum += amplitude * perlin(seed, salt + octave * 7919, x, z, cell);
			norm += amplitude;
			amplitude *= 0.5;
			cell *= 0.5;
		}
		return sum / norm;
	}

	/**
	 * Cellular (Worley) noise over jittered points one per {@code cell}-block square: {nearest distance, second
	 * distance, nearest point x, nearest point z, nearest cell x, nearest cell z} in blocks / cell coordinates. Use the
	 * nearest cell as a region id ({@link #regionId}) and {@code second - nearest} near 0 as a border.
	 */
	public static double[] cellular(long seed, int salt, double x, double z, double cell) {
		int cx = (int) Math.floor(x / cell);
		int cz = (int) Math.floor(z / cell);
		double best = Double.MAX_VALUE, second = Double.MAX_VALUE;
		double bestX = 0, bestZ = 0;
		int bestCellX = cx, bestCellZ = cz;
		for (int ox = -1; ox <= 1; ox++) {
			for (int oz = -1; oz <= 1; oz++) {
				long hash = hash(seed, salt, cx + ox, cz + oz);
				double px = (cx + ox + unit(hash)) * cell;
				double pz = (cz + oz + unit(mix(hash))) * cell;
				double distance = Math.sqrt((px - x) * (px - x) + (pz - z) * (pz - z));
				if (distance < best) {
					second = best;
					best = distance;
					bestX = px;
					bestZ = pz;
					bestCellX = cx + ox;
					bestCellZ = cz + oz;
				} else if (distance < second) {
					second = distance;
				}
			}
		}
		return new double[] {best, second, bestX, bestZ, bestCellX, bestCellZ};
	}

	/** The Voronoi region (cell x, cell z packed) containing (x, z) for {@link #cellular}'s points. */
	public static long regionId(long seed, int salt, double x, double z, double cell) {
		double[] result = cellular(seed, salt, x, z, cell);
		return ((long) (int) result[4] << 32) | ((int) result[5] & 0xFFFFFFFFL);
	}

	// ---- math

	public static double smooth(double t) {
		return t * t * (3 - 2 * t);
	}

	public static double fade(double t) {
		return t * t * t * (t * (t * 6 - 15) + 10);
	}

	public static double lerp(double t, double a, double b) {
		return a + (b - a) * t;
	}

	public static double clamp(double value, double min, double max) {
		return value < min ? min : value > max ? max : value;
	}

	private static double gradient(long seed, int salt, int x, int z, double dx, double dz) {
		int which = (int) (hash(seed, salt, x, z) >>> 61);
		return switch (which) {
			case 0 -> dx + dz;
			case 1 -> dx - dz;
			case 2 -> -dx + dz;
			case 3 -> -dx - dz;
			case 4 -> dx * 1.4142;
			case 5 -> -dx * 1.4142;
			case 6 -> dz * 1.4142;
			default -> -dz * 1.4142;
		} * 0.7071;
	}
}
