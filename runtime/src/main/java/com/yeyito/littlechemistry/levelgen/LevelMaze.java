package com.yeyito.littlechemistry.levelgen;

/**
 * An endless maze on a grid of square cells {@code cell} blocks apart, walls one block thick on each cell's west and
 * north side. Each region of {@code region} x {@code region} cells is a perfect maze (one path between any two cells),
 * regions connect through a few openings per side, and {@code loops} opens extra walls so there is more than one way
 * round. Pure and cached: ask about any cell from any chunk.
 *
 * <pre>{@code
 * LevelMaze maze = LevelMaze.of(c.seed(), 2).cell(4).region(16).loops(0.08);
 * if (maze.wall(x, z)) c.column(x, z, 1, 4, wall);
 * }</pre>
 */
public final class LevelMaze {
	public static final int EAST = 0;
	public static final int SOUTH = 1;
	public static final int WEST = 2;
	public static final int NORTH = 3;

	private final long seed;
	private final int salt;
	private final int cell;
	private final int region;
	private final double loops;
	private final long key;

	private LevelMaze(long seed, int salt, int cell, int region, double loops) {
		this.seed = seed;
		this.salt = salt;
		this.cell = Math.max(2, Math.min(cell, 64));
		this.region = Math.max(2, Math.min(region, 64));
		this.loops = LevelNoise.clamp(loops, 0, 1);
		this.key = LevelNoise.mix(LevelNoise.mix(salt * 31L + this.cell) * 31 + this.region) ^ Double.doubleToLongBits(this.loops);
	}

	/** Cells 4 blocks apart (3-wide halls), regions of 16x16 cells, 5% extra openings. */
	public static LevelMaze of(long seed, int salt) {
		return new LevelMaze(seed, salt, 4, 16, 0.05);
	}

	/** Distance between walls in blocks (2-64): halls are {@code size - 1} wide. */
	public LevelMaze cell(int size) {
		return new LevelMaze(seed, salt, size, region, loops);
	}

	/** Cells per region side (2-64). */
	public LevelMaze region(int cells) {
		return new LevelMaze(seed, salt, cell, cells, loops);
	}

	/** Chance (0-1) that a wall a perfect maze would keep is opened anyway. */
	public LevelMaze loops(double chance) {
		return new LevelMaze(seed, salt, cell, region, chance);
	}

	public int cellSize() {
		return cell;
	}

	/** Whether cell (cx, cz) has a passage towards {@code direction} (EAST, SOUTH, WEST, NORTH). */
	public boolean open(int cx, int cz, int direction) {
		return switch (direction & 3) {
			case EAST -> eastOpen(cx, cz);
			case SOUTH -> southOpen(cx, cz);
			case WEST -> eastOpen(cx - 1, cz);
			default -> southOpen(cx, cz - 1);
		};
	}

	/** Whether column (x, z) is wall. */
	public boolean wall(int x, int z) {
		int lx = Math.floorMod(x, cell);
		int lz = Math.floorMod(z, cell);
		if (lx != 0 && lz != 0) return false;
		if (lx == 0 && lz == 0) return true;
		int cx = Math.floorDiv(x, cell);
		int cz = Math.floorDiv(z, cell);
		return lx == 0 ? !open(cx, cz, WEST) : !open(cx, cz, NORTH);
	}

	/** The cell holding block coordinate {@code c}. */
	public int cellOf(int c) {
		return Math.floorDiv(c, cell);
	}

	/** How many passages cell (cx, cz) has (1 = dead end). */
	public int exits(int cx, int cz) {
		int count = 0;
		for (int direction = 0; direction < 4; direction++) if (open(cx, cz, direction)) count++;
		return count;
	}

	private boolean eastOpen(int cx, int cz) {
		int rx = Math.floorDiv(cx, region), rz = Math.floorDiv(cz, region);
		int lx = cx - rx * region, lz = cz - rz * region;
		if (lx == region - 1) return border(rx, rz, lz, true);
		return block(rx, rz)[(lz * region + lx) * 2];
	}

	private boolean southOpen(int cx, int cz) {
		int rx = Math.floorDiv(cx, region), rz = Math.floorDiv(cz, region);
		int lx = cx - rx * region, lz = cz - rz * region;
		if (lz == region - 1) return border(rx, rz, lx, false);
		return block(rx, rz)[(lz * region + lx) * 2 + 1];
	}

	/** Openings through a region's east or south side: about one per four cells, at least one. */
	private boolean border(int rx, int rz, int along, boolean east) {
		int openings = Math.max(1, region / 4);
		int segment = region / openings;
		int index = Math.min(along / Math.max(1, segment), openings - 1);
		long h = LevelNoise.hash(seed, salt ^ (east ? 0xEA57 : 0x5047), rx * 64 + index, rz);
		int start = index * segment;
		int length = index == openings - 1 ? region - start : segment;
		int pick = start + (int) Long.remainderUnsigned(h, Math.max(1, length));
		if (along == pick) return true;
		return LevelNoise.random(seed, salt ^ 0x1009, rx * 64 + along, rz * 2 + (east ? 0 : 1)) < loops;
	}

	/** {east, south} open flags per cell of a region (Kruskal over hash-ordered walls). Shared: do not modify. */
	private boolean[] block(int rx, int rz) {
		return LevelMemo.get(seed, key, rx, rz, (s, a, b) -> build(a, b));
	}

	private boolean[] build(int rx, int rz) {
		int n = region;
		int walls = 0;
		long[] order = new long[2 * n * n];
		for (int z = 0; z < n; z++) {
			for (int x = 0; x < n; x++) {
				for (int side = 0; side < 2; side++) {
					if (side == 0 && x == n - 1 || side == 1 && z == n - 1) continue;
					int index = (z * n + x) * 2 + side;
					long h = LevelNoise.hash(seed, salt ^ 0x4B5, rx * 4096 + x * 2 + side, rz * 4096 + z);
					order[walls++] = (h & ~0xFFFFFL) | index;
				}
			}
		}
		long[] sorted = java.util.Arrays.copyOf(order, walls);
		java.util.Arrays.sort(sorted);
		int[] parent = new int[n * n];
		for (int i = 0; i < parent.length; i++) parent[i] = i;
		boolean[] open = new boolean[2 * n * n];
		for (long entry : sorted) {
			int index = (int) (entry & 0xFFFFF);
			int cellIndex = index / 2;
			int other = index % 2 == 0 ? cellIndex + 1 : cellIndex + n;
			int a = find(parent, cellIndex), b = find(parent, other);
			if (a != b) {
				parent[a] = b;
				open[index] = true;
			} else if (LevelNoise.unit(LevelNoise.mix(entry)) < loops) {
				open[index] = true;
			}
		}
		return open;
	}

	private static int find(int[] parent, int i) {
		while (parent[i] != i) {
			parent[i] = parent[parent[i]];
			i = parent[i];
		}
		return i;
	}
}
