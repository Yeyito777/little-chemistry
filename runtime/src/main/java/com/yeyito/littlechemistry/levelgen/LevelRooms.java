package com.yeyito.littlechemistry.levelgen;

import java.util.ArrayList;
import java.util.List;

/**
 * An endless floor plan of rooms: the plane is cut into square regions, each region split recursively into rooms of
 * {@code min}..{@code max} blocks separated by one-block walls, every split wall gets a doorway (so every room of a
 * region is reachable), and every region border gets doorways where both sides are floor (so the whole plan is one
 * connected place). Pure and cached ({@link LevelMemo}): ask about any column from any chunk.
 *
 * <pre>{@code
 * LevelRooms plan = LevelRooms.of(c.seed(), 1).region(64).rooms(4, 14).doors(2).openness(0.1);
 * if (plan.wall(x, z)) ... else if (plan.door(x, z)) ... else { Rect room = plan.room(x, z); ... }
 * }</pre>
 */
public final class LevelRooms {
	public static final byte FLOOR = 0;
	public static final byte WALL = 1;
	public static final byte DOOR = 2;

	private final long seed;
	private final int salt;
	private final int region;
	private final int min;
	private final int max;
	private final int doorWidth;
	private final double openness;
	private final int edgeDoors;
	private final long key;

	private LevelRooms(long seed, int salt, int region, int min, int max, int doorWidth, double openness, int edgeDoors) {
		this.seed = seed;
		this.salt = salt;
		this.region = Math.max(8, Math.min(256, region));
		this.min = Math.max(1, Math.min(min, this.region / 3));
		this.max = Math.max(this.min * 2 + 1, Math.min(max, this.region));
		this.doorWidth = Math.max(1, Math.min(doorWidth, this.min));
		this.openness = LevelNoise.clamp(openness, 0, 1);
		this.edgeDoors = Math.max(1, Math.min(edgeDoors, 8));
		long k = salt;
		for (long part : new long[] {this.region, this.min, this.max, this.doorWidth, Double.doubleToLongBits(this.openness),
				this.edgeDoors}) {
			k = LevelNoise.mix(k * 31 + part);
		}
		this.key = k;
	}

	/** A plan with regions of 64, rooms 4..14 wide, 2-wide doors, 10% of walls left out, 2 doors per region side. */
	public static LevelRooms of(long seed, int salt) {
		return new LevelRooms(seed, salt, 64, 4, 14, 2, 0.1, 2);
	}

	/** Region size in blocks (8-256); rooms never cross a region border. */
	public LevelRooms region(int size) {
		return new LevelRooms(seed, salt, size, min, max, doorWidth, openness, edgeDoors);
	}

	/** Room interiors are split until no side is longer than {@code max}; no side is shorter than {@code min}. */
	public LevelRooms rooms(int min, int max) {
		return new LevelRooms(seed, salt, region, min, max, doorWidth, openness, edgeDoors);
	}

	public LevelRooms doors(int width) {
		return new LevelRooms(seed, salt, region, min, max, width, openness, edgeDoors);
	}

	/** Chance (0-1) that a wall between two rooms is left out entirely, joining them into a bigger space. */
	public LevelRooms openness(double chance) {
		return new LevelRooms(seed, salt, region, min, max, doorWidth, chance, edgeDoors);
	}

	/** Doorways per region side (1-8). */
	public LevelRooms edgeDoors(int count) {
		return new LevelRooms(seed, salt, region, min, max, doorWidth, openness, count);
	}

	public int regionSize() {
		return region;
	}

	/** {@link #FLOOR}, {@link #WALL}, or {@link #DOOR} (a gap in a wall) at column (x, z). */
	public byte at(int x, int z) {
		Plan plan = plan(LevelGrid.cell(x, region), LevelGrid.cell(z, region));
		return plan.cells[LevelGrid.local(z, region) * region + LevelGrid.local(x, region)];
	}

	public boolean wall(int x, int z) {
		return at(x, z) == WALL;
	}

	public boolean door(int x, int z) {
		return at(x, z) == DOOR;
	}

	/** The room whose interior holds (x, z) in absolute blocks, or null on a wall, doorway, or left-out wall. */
	public LevelGrid.Rect room(int x, int z) {
		Plan plan = plan(LevelGrid.cell(x, region), LevelGrid.cell(z, region));
		int index = plan.roomOf[LevelGrid.local(z, region) * region + LevelGrid.local(x, region)];
		return index < 0 ? null : plan.rooms.get(index);
	}

	/** A stable id of the room at (x, z) (for per-room rolls), or 0 on a wall or doorway. */
	public long roomId(int x, int z) {
		LevelGrid.Rect room = room(x, z);
		return room == null ? 0 : LevelNoise.hash(seed, salt, room.x(), room.z());
	}

	/** The whole plan of region (regionX, regionZ). */
	public Plan plan(int regionX, int regionZ) {
		return LevelMemo.get(seed, key ^ 0x5157L, regionX, regionZ, (s, rx, rz) -> full(rx, rz));
	}

	/**
	 * One region's plan: {@code cells[localZ * size + localX]} (FLOOR/WALL/DOOR), the room index of each cell (-1 on
	 * walls), and the rooms in absolute coordinates. Shared: do not modify.
	 */
	public record Plan(int regionX, int regionZ, int size, byte[] cells, short[] roomOf, List<LevelGrid.Rect> rooms) {
	}

	private record Interior(byte[] cells, short[] roomOf, List<LevelGrid.Rect> rooms) {
	}

	private Interior interior(int rx, int rz) {
		return LevelMemo.get(seed, key ^ 0x1A7EL, rx, rz, (s, a, b) -> buildInterior(a, b));
	}

	private Interior buildInterior(int rx, int rz) {
		byte[] cells = new byte[region * region];
		short[] roomOf = new short[region * region];
		java.util.Arrays.fill(roomOf, (short) -1);
		for (int i = 0; i < region; i++) {
			cells[i] = WALL; // z = 0 line
			cells[i * region] = WALL; // x = 0 line
		}
		List<int[]> localRooms = new ArrayList<>();
		split(rx, rz, 1, 1, region - 1, region - 1, 0, cells, localRooms);
		List<LevelGrid.Rect> rooms = new ArrayList<>();
		for (int[] room : localRooms) {
			short index = (short) rooms.size();
			rooms.add(new LevelGrid.Rect(rx * region + room[0], rz * region + room[1], room[2], room[3]));
			for (int z = room[1]; z < room[1] + room[3]; z++) {
				for (int x = room[0]; x < room[0] + room[2]; x++) roomOf[z * region + x] = index;
			}
		}
		return new Interior(cells, roomOf, List.copyOf(rooms));
	}

	private void split(int rx, int rz, int x, int z, int w, int d, int depth, byte[] cells, List<int[]> rooms) {
		boolean canX = w > max && w >= 2 * min + 1;
		boolean canZ = d > max && d >= 2 * min + 1;
		if (!canX && !canZ || depth > 24) {
			rooms.add(new int[] {x, z, w, d});
			return;
		}
		long h = LevelNoise.hash(seed, salt ^ 0x3F1, rx * 4096 + x, rz * 4096 + z);
		boolean alongX = canX && (!canZ || (w > d ? LevelNoise.unit(h) < 0.75 : LevelNoise.unit(h) < 0.25));
		int length = alongX ? w : d;
		int line = min + (int) Long.remainderUnsigned(LevelNoise.mix(h + 1), (long) length - 2 * min);
		boolean open = LevelNoise.unit(LevelNoise.mix(h + 2)) < openness;
		int span = alongX ? d : w;
		int door = (int) Long.remainderUnsigned(LevelNoise.mix(h + 3), Math.max(1, span - doorWidth + 1));
		for (int along = 0; along < span; along++) {
			int cx = alongX ? x + line : x + along;
			int cz = alongX ? z + along : z + line;
			boolean gap = along >= door && along < door + doorWidth;
			cells[cz * region + cx] = open ? FLOOR : gap ? DOOR : WALL;
		}
		if (alongX) {
			split(rx, rz, x, z, line, d, depth + 1, cells, rooms);
			split(rx, rz, x + line + 1, z, w - line - 1, d, depth + 1, cells, rooms);
		} else {
			split(rx, rz, x, z, w, line, depth + 1, cells, rooms);
			split(rx, rz, x, z + line + 1, w, d - line - 1, depth + 1, cells, rooms);
		}
	}

	private Plan full(int rx, int rz) {
		Interior here = interior(rx, rz);
		Interior west = interior(rx - 1, rz);
		Interior north = interior(rx, rz - 1);
		byte[] cells = here.cells.clone();
		borderDoors(rx, rz, cells, here, west, true);
		borderDoors(rx, rz, cells, here, north, false);
		return new Plan(rx, rz, region, cells, here.roomOf, here.rooms);
	}

	/** Doorways in this region's west (x = 0) or north (z = 0) border line where both sides are floor. */
	private void borderDoors(int rx, int rz, byte[] cells, Interior here, Interior other, boolean west) {
		int placed = 0;
		for (int attempt = 0; attempt < 24 && placed < edgeDoors; attempt++) {
			long h = LevelNoise.hash(seed, salt ^ (west ? 0x77E : 0x70F), rx * 31 + attempt, rz);
			int at = 1 + (int) Long.remainderUnsigned(h, Math.max(1, region - 1 - doorWidth));
			boolean clear = true;
			for (int k = 0; k < doorWidth && clear; k++) {
				int along = at + k;
				int inside = west ? along * region + 1 : region + along;
				int outside = west ? along * region + region - 1 : (region - 1) * region + along;
				int line = west ? along * region : along;
				clear = here.cells[inside] == FLOOR && other.cells[outside] == FLOOR && cells[line] == WALL;
			}
			if (!clear) continue;
			for (int k = 0; k < doorWidth; k++) cells[west ? (at + k) * region : at + k] = DOOR;
			placed++;
		}
		if (placed == 0) {
			// No spot found where both sides are open (rare): a doorway mid-side, best effort.
			int at = region / 2;
			for (int k = 0; k < doorWidth; k++) cells[west ? (at + k) * region : at + k] = DOOR;
		}
	}
}
