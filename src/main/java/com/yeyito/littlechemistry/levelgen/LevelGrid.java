package com.yeyito.littlechemistry.levelgen;

/**
 * Pure grid and lattice helpers: regular cells, irregular infinite lattices (strips of varying width, like rooms of
 * different sizes), and rectangles. All are functions of (seed, salt, coordinate), so neighbouring chunks agree.
 */
public final class LevelGrid {
	private LevelGrid() {
	}

	/** The cell of a regular grid of {@code size} that holds {@code c} (floor division). */
	public static int cell(int c, int size) {
		return Math.floorDiv(c, size);
	}

	/** {@code c}'s offset inside its cell, 0..size-1. */
	public static int local(int c, int size) {
		return Math.floorMod(c, size);
	}

	/** A strip of an irregular lattice: {@code start} (its first coordinate), {@code length}, and an {@code id}. */
	public record Span(int start, int length, long id) {
		public int end() {
			return start + length - 1;
		}

		public boolean contains(int c) {
			return c >= start && c < start + length;
		}

		/** {@code c} relative to the start. */
		public int offset(int c) {
			return c - start;
		}
	}

	/**
	 * The strip holding {@code c} of an infinite line cut into strips {@code min}..{@code max} long (min >= 1), the
	 * same for every caller. Use one per axis (different salts) for a lattice of rooms of varying size: walls stand at
	 * each span's {@code start}.
	 */
	public static Span span(long seed, int salt, int c, int min, int max) {
		min = Math.max(1, min);
		max = Math.max(min, max);
		int period = Math.max(max * 8, min * 2);
		int block = Math.floorDiv(c, period);
		int base = block * period;
		int start = 0;
		int index = 0;
		while (true) {
			int remaining = period - start;
			int length;
			if (remaining <= max) {
				length = remaining;
			} else if (remaining < max + min) {
				length = remaining - min; // leave room for one more full-size strip
				if (length < min) length = remaining;
			} else {
				length = LevelNoise.range(seed, salt, block, index, min, max);
			}
			if (c < base + start + length) return new Span(base + start, length, ((long) block << 20) ^ index);
			start += length;
			index++;
		}
	}

	/** An axis-aligned rectangle of blocks [x, x + width) x [z, z + depth). */
	public record Rect(int x, int z, int width, int depth) {
		public int maxX() {
			return x + width - 1;
		}

		public int maxZ() {
			return z + depth - 1;
		}

		public boolean contains(int px, int pz) {
			return px >= x && px < x + width && pz >= z && pz < z + depth;
		}

		public boolean intersects(Rect other) {
			return x < other.x + other.width && other.x < x + width && z < other.z + other.depth && other.z < z + depth;
		}

		public int centerX() {
			return x + width / 2;
		}

		public int centerZ() {
			return z + depth / 2;
		}

		/** True on the rectangle's outermost ring. */
		public boolean edge(int px, int pz) {
			return contains(px, pz) && (px == x || pz == z || px == maxX() || pz == maxZ());
		}

		public Rect inset(int amount) {
			return new Rect(x + amount, z + amount, Math.max(0, width - 2 * amount), Math.max(0, depth - 2 * amount));
		}
	}
}
