package com.yeyito.littlechemistry.screenfx;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import java.util.Arrays;

/**
 * An immutable snapshot of every moving light source near the camera, queried by block position from the render thread
 * and from chunk-meshing worker threads at the same time. Sources are bucketed by the 16x16x16 sections their light
 * reaches, so a query costs one hash lookup plus a distance check for the few sources that can reach that section.
 *
 * <p>A source of level {@code L} at distance {@code d} (block centre to the source's exact position) lights a block to
 * {@code floor(L - d)}, so light follows the carrier smoothly instead of snapping to the block grid.</p>
 */
public final class DynamicLightField {
	public static final DynamicLightField EMPTY = new DynamicLightField(new double[0], new double[0], new double[0],
			new int[0], new int[0], 0);

	private final double[] xs;
	private final double[] ys;
	private final double[] zs;
	private final int[] levels;
	private final int[] colors;
	private final int count;
	private final boolean anyTinted;
	private final Long2ObjectOpenHashMap<int[]> bySection;

	public DynamicLightField(double[] xs, double[] ys, double[] zs, int[] levels, int[] colors, int count) {
		this.xs = xs;
		this.ys = ys;
		this.zs = zs;
		this.levels = levels;
		this.colors = colors;
		this.count = count;
		boolean tinted = false;
		Long2ObjectOpenHashMap<int[]> sections = new Long2ObjectOpenHashMap<>(Math.max(4, count * 8));
		for (int index = 0; index < count; index++) {
			if ((colors[index] & 0xFFFFFF) != DynamicLightSpec.WHITE) tinted = true;
			int reach = levels[index];
			int minX = floor(xs[index] - reach) >> 4, maxX = floor(xs[index] + reach) >> 4;
			int minY = floor(ys[index] - reach) >> 4, maxY = floor(ys[index] + reach) >> 4;
			int minZ = floor(zs[index] - reach) >> 4, maxZ = floor(zs[index] + reach) >> 4;
			for (int sx = minX; sx <= maxX; sx++) {
				for (int sy = minY; sy <= maxY; sy++) {
					for (int sz = minZ; sz <= maxZ; sz++) {
						long key = sectionKey(sx, sy, sz);
						int[] list = sections.get(key);
						if (list == null) {
							sections.put(key, new int[] {index});
						} else {
							int[] grown = Arrays.copyOf(list, list.length + 1);
							grown[list.length] = index;
							sections.put(key, grown);
						}
					}
				}
			}
		}
		this.anyTinted = tinted;
		this.bySection = sections;
	}

	public int count() {
		return count;
	}

	public boolean isEmpty() {
		return count == 0;
	}

	public boolean anyTinted() {
		return anyTinted;
	}

	/** The strongest moving light reaching block {@code (x, y, z)}, 0..15. */
	public int level(int x, int y, int z) {
		if (count == 0) return 0;
		int[] candidates = bySection.get(sectionKey(x >> 4, y >> 4, z >> 4));
		if (candidates == null) return 0;
		double cx = x + 0.5, cy = y + 0.5, cz = z + 0.5;
		int best = 0;
		for (int index : candidates) {
			int level = levels[index];
			if (level <= best) continue;
			double dx = cx - xs[index], dy = cy - ys[index], dz = cz - zs[index];
			double squared = dx * dx + dy * dy + dz * dz;
			if (squared >= level * level) continue;
			int lit = (int) (level - Math.sqrt(squared));
			if (lit > best) best = lit;
		}
		return Math.min(15, best);
	}

	/**
	 * The coloured share of the moving light at a block: {@code strength << 24 | rgb}, strength 0..255 being how much the
	 * tinted sources outshine the rest there. 0 when nothing tinted reaches it.
	 */
	public int tint(int x, int y, int z) {
		if (!anyTinted) return 0;
		int[] candidates = bySection.get(sectionKey(x >> 4, y >> 4, z >> 4));
		if (candidates == null) return 0;
		double cx = x + 0.5, cy = y + 0.5, cz = z + 0.5;
		double total = 0, tinted = 0, r = 0, g = 0, b = 0, strongest = 0;
		for (int index : candidates) {
			int level = levels[index];
			double dx = cx - xs[index], dy = cy - ys[index], dz = cz - zs[index];
			double squared = dx * dx + dy * dy + dz * dz;
			if (squared >= level * level) continue;
			double contribution = level - Math.sqrt(squared);
			total += contribution;
			strongest = Math.max(strongest, contribution);
			int color = colors[index] & 0xFFFFFF;
			if (color == DynamicLightSpec.WHITE) continue;
			tinted += contribution;
			r += contribution * ((color >> 16) & 255);
			g += contribution * ((color >> 8) & 255);
			b += contribution * (color & 255);
		}
		if (tinted <= 0) return 0;
		int strength = (int) Math.round(255 * (tinted / total) * Math.min(1, strongest / 15.0));
		int rgb = (int) Math.round(r / tinted) << 16 | (int) Math.round(g / tinted) << 8 | (int) Math.round(b / tinted);
		return Math.max(0, Math.min(255, strength)) << 24 | rgb;
	}

	/** Multiplies an ARGB vertex colour toward a {@link #tint} result (its strength scaled by {@code amount}). */
	public static int applyTint(int argb, int tint, float amount) {
		int strength = tint >>> 24;
		if (strength == 0) return argb;
		float w = strength / 255.0F * amount;
		// Normalise the tint so its brightest channel is 1: tinting colours light without darkening it overall.
		int tr = (tint >> 16) & 255, tg = (tint >> 8) & 255, tb = tint & 255;
		float peak = Math.max(1, Math.max(tr, Math.max(tg, tb)));
		float mr = 1 + (tr / peak - 1) * w, mg = 1 + (tg / peak - 1) * w, mb = 1 + (tb / peak - 1) * w;
		int a = argb >>> 24;
		int r = Math.round(((argb >> 16) & 255) * mr);
		int g = Math.round(((argb >> 8) & 255) * mg);
		int b = Math.round((argb & 255) * mb);
		return a << 24 | r << 16 | g << 8 | b;
	}

	public static long sectionKey(int sx, int sy, int sz) {
		return ((long) sx & 0x3FFFFF) << 42 | ((long) sy & 0xFFFFF) << 22 | (long) sz & 0x3FFFFF;
	}

	private static int floor(double value) {
		int truncated = (int) value;
		return value < truncated ? truncated - 1 : truncated;
	}
}
