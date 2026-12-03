package com.yeyito.littlechemistry.space;

/**
 * Bakes the planet texture once: the top half is the surface (world biome colours, polar ice, mottling; alpha marks
 * open water for sun glint), the bottom half is a cloud layer. Equirectangular, longitude across, latitude down, in the
 * same frame the space shader uses. Pure Java so it runs off the render thread and can be tested.
 */
public final class PlanetBake {
	public static final int WIDTH = 1024;
	public static final int HALF = 512;

	private PlanetBake() {
	}

	/** ARGB pixels, WIDTH x (2 * HALF). {@code map} may be null for a generic planet (e.g. a server without the mod). */
	public static int[] bake(PlanetMapData map, long seed) {
		int[] pixels = new int[WIDTH * HALF * 2];
		Noise noise = new Noise(seed);
		for (int v = 0; v < HALF; v++) {
			double lat = ((v + 0.5) / HALF - 0.5) * Math.PI;
			double cosLat = Math.cos(lat);
			double sinLat = Math.sin(lat);
			for (int u = 0; u < WIDTH; u++) {
				double lon = (u + 0.5) / WIDTH * Math.PI * 2 - Math.PI;
				double qx = cosLat * Math.sin(lon);
				double qy = cosLat * Math.cos(lon);
				double qz = sinLat;
				pixels[v * WIDTH + u] = surface(map, noise, u, v, qx, qy, qz, lat);
				pixels[(HALF + v) * WIDTH + u] = clouds(noise, qx, qy, qz, lat);
			}
		}
		return pixels;
	}

	private static int surface(PlanetMapData map, Noise noise, int u, int v, double qx, double qy, double qz, double lat) {
		double r, g, b, water;
		if (map != null) {
			double mx = (u + 0.5) / WIDTH * map.width() - 0.5;
			double my = Math.clamp((v + 0.5) / HALF * map.height() - 0.5, 0.0, map.height() - 1.0);
			int x0 = (int) Math.floor(mx);
			int y0 = (int) Math.floor(my);
			double fx = mx - x0;
			double fy = my - y0;
			double[] acc = new double[4];
			accumulate(acc, map, x0, y0, (1 - fx) * (1 - fy));
			accumulate(acc, map, x0 + 1, y0, fx * (1 - fy));
			accumulate(acc, map, x0, y0 + 1, (1 - fx) * fy);
			accumulate(acc, map, x0 + 1, y0 + 1, fx * fy);
			r = acc[0];
			g = acc[1];
			b = acc[2];
			water = acc[3];
		} else {
			double continents = noise.fbm(qx * 1.8, qy * 1.8, qz * 1.8, 6);
			double land = smooth(0.50, 0.53, continents);
			double moisture = noise.fbm(qx * 3 + 11, qy * 3, qz * 3, 4);
			double heat = Math.cos(lat) - 0.25 * (moisture - 0.5);
			double[] green = {0.29, 0.50, 0.20};
			double[] dry = {0.78, 0.70, 0.48};
			double[] cold = {0.36, 0.45, 0.34};
			double desert = smooth(0.85, 0.95, heat) * smooth(0.55, 0.42, moisture);
			double tundra = smooth(0.55, 0.40, heat);
			double lr = green[0] + (dry[0] - green[0]) * desert + (cold[0] - green[0]) * tundra;
			double lg = green[1] + (dry[1] - green[1]) * desert + (cold[1] - green[1]) * tundra;
			double lb = green[2] + (dry[2] - green[2]) * desert + (cold[2] - green[2]) * tundra;
			double depth = smooth(0.50, 0.30, continents);
			double or = 0.05 + 0.04 * (1 - depth), og = 0.13 + 0.08 * (1 - depth), ob = 0.30 + 0.12 * (1 - depth);
			r = or + (lr - or) * land;
			g = og + (lg - og) * land;
			b = ob + (lb - ob) * land;
			water = 1 - land;
		}
		// Mottling so the land reads as terrain rather than flat biome patches.
		double mottle = noise.fbm(qx * 38, qy * 38, qz * 38, 3) - 0.5;
		double shade = 1.0 + mottle * (0.28 * (1 - water) + 0.08 * water);
		r *= shade;
		g *= shade;
		b *= shade;
		// Polar ice, with ragged edges; it also hides the equirectangular pinch at the poles.
		double edge = Math.toRadians(68 + 7 * (noise.fbm(qx * 6 + 3, qy * 6, qz * 6, 3) - 0.5) * 2);
		double ice = smooth(edge - 0.04, edge + 0.02, Math.abs(lat));
		r += (0.92 - r) * ice;
		g += (0.95 - g) * ice;
		b += (0.98 - b) * ice;
		water *= 1 - ice;
		return argb(water, r, g, b);
	}

	private static void accumulate(double[] acc, PlanetMapData map, int x, int y, double weight) {
		int wx = Math.floorMod(x, map.width());
		int wy = Math.clamp(y, 0, map.height() - 1);
		int rgb = map.colorAt(wx, wy);
		double r = ((rgb >> 16) & 0xFF) / 255.0;
		double g = ((rgb >> 8) & 0xFF) / 255.0;
		double b = (rgb & 0xFF) / 255.0;
		acc[0] += r * weight;
		acc[1] += g * weight;
		acc[2] += b * weight;
		acc[3] += (isWater(rgb) ? 1 : 0) * weight;
	}

	/** Open water in the palette: clearly blue (frozen oceans are whitish and count as ice). */
	static boolean isWater(int rgb) {
		int r = (rgb >> 16) & 0xFF;
		int g = (rgb >> 8) & 0xFF;
		int b = rgb & 0xFF;
		return b > r + 40 && b >= g && r < 140;
	}

	private static int clouds(Noise noise, double qx, double qy, double qz, double lat) {
		double wx = noise.fbm(qx * 4 + 5.1, qy * 4, qz * 4, 3) - 0.5;
		double wy = noise.fbm(qx * 4, qy * 4 + 9.7, qz * 4, 3) - 0.5;
		double wz = noise.fbm(qx * 4, qy * 4, qz * 4 + 2.3, 3) - 0.5;
		double c = noise.fbm(qx * 3.2 + wx * 1.4, qy * 3.2 + wy * 1.4, qz * 3.2 + wz * 1.4, 6);
		// More cloud at the equator and mid-latitude storm tracks, less over the subtropics.
		double absLat = Math.abs(Math.toDegrees(lat));
		double bands = 0.85 + 0.15 * Math.cos(Math.toRadians(absLat * 6));
		double density = smooth(0.50, 0.70, c * bands);
		int value = (int) Math.round(Math.clamp(density, 0, 1) * 255);
		return 0xFF000000 | (value << 16) | (value << 8) | value;
	}

	private static double smooth(double edge0, double edge1, double x) {
		double t = Math.clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
		return t * t * (3 - 2 * t);
	}

	private static int argb(double a, double r, double g, double b) {
		return ((int) Math.round(Math.clamp(a, 0, 1) * 255) << 24)
				| ((int) Math.round(Math.clamp(r, 0, 1) * 255) << 16)
				| ((int) Math.round(Math.clamp(g, 0, 1) * 255) << 8)
				| (int) Math.round(Math.clamp(b, 0, 1) * 255);
	}

	/** Seeded 3D value noise; continuous across the sphere, so the planet has no seams. */
	static final class Noise {
		private final long seed;

		Noise(long seed) {
			this.seed = seed;
		}

		double fbm(double x, double y, double z, int octaves) {
			double sum = 0;
			double amplitude = 0.5;
			double norm = 0;
			for (int i = 0; i < octaves; i++) {
				sum += value(x, y, z, i) * amplitude;
				norm += amplitude;
				x = x * 2.03 + 1.7;
				y = y * 2.03 + 9.2;
				z = z * 2.03 + 3.1;
				amplitude *= 0.5;
			}
			return sum / norm;
		}

		private double value(double x, double y, double z, int octave) {
			int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y), z0 = (int) Math.floor(z);
			double fx = x - x0, fy = y - y0, fz = z - z0;
			double sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy), sz = fz * fz * (3 - 2 * fz);
			double c000 = hash(x0, y0, z0, octave), c100 = hash(x0 + 1, y0, z0, octave);
			double c010 = hash(x0, y0 + 1, z0, octave), c110 = hash(x0 + 1, y0 + 1, z0, octave);
			double c001 = hash(x0, y0, z0 + 1, octave), c101 = hash(x0 + 1, y0, z0 + 1, octave);
			double c011 = hash(x0, y0 + 1, z0 + 1, octave), c111 = hash(x0 + 1, y0 + 1, z0 + 1, octave);
			double x00 = c000 + (c100 - c000) * sx, x10 = c010 + (c110 - c010) * sx;
			double x01 = c001 + (c101 - c001) * sx, x11 = c011 + (c111 - c011) * sx;
			double y0v = x00 + (x10 - x00) * sy, y1v = x01 + (x11 - x01) * sy;
			return y0v + (y1v - y0v) * sz;
		}

		private double hash(int x, int y, int z, int octave) {
			long h = seed ^ (x * 0x9E3779B97F4A7C15L) ^ (y * 0xC2B2AE3D27D4EB4FL) ^ (z * 0x165667B19E3779F9L)
					^ (octave * 0x27D4EB2F165667C5L);
			h = (h ^ (h >>> 31)) * 0x7FB5D329728EA185L;
			h = (h ^ (h >>> 27)) * 0x81DADEF4BC2DD44DL;
			h ^= h >>> 33;
			return (h >>> 11) * 0x1.0p-53;
		}
	}
}
