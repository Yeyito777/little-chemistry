package com.yeyito.littlechemistry.levelgen;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * One chunk being generated: a 16 x height x 16 column of blocks in absolute coordinates. Writes outside the chunk or
 * the level's height are ignored, so code can draw shapes that cross chunk borders and each chunk keeps its own part.
 * Resolve blocks once per call with {@link #block} (outside loops), then {@link #set}/{@link #fill}.
 */
public final class LevelCanvas {
	private static final Pattern KIND = Pattern.compile("[a-z0-9_]{1,32}");

	private final LevelBinding binding;
	private final int chunkX;
	private final int chunkZ;
	private final int minX;
	private final int minZ;
	private final int minY;
	private final int height;
	final short[] blocks;
	final List<Container> containers = new ArrayList<>();
	final List<LevelMarker> markers = new ArrayList<>();
	int written;

	record Container(int x, int y, int z, @Nullable String table, @Nullable LevelLoot loot) {
	}

	LevelCanvas(LevelBinding binding, int chunkX, int chunkZ) {
		this.binding = binding;
		this.chunkX = chunkX;
		this.chunkZ = chunkZ;
		this.minX = chunkX << 4;
		this.minZ = chunkZ << 4;
		this.minY = binding.minY;
		this.height = binding.height;
		this.blocks = new short[256 * height];
	}

	// ---- where

	/** The realm's seed (fixed for the realm). */
	public long seed() {
		return binding.seed;
	}

	public int chunkX() {
		return chunkX;
	}

	public int chunkZ() {
		return chunkZ;
	}

	/** Lowest x of this chunk. */
	public int minX() {
		return minX;
	}

	/** Highest x of this chunk (minX + 15). */
	public int maxX() {
		return minX + 15;
	}

	public int minZ() {
		return minZ;
	}

	public int maxZ() {
		return minZ + 15;
	}

	/** Lowest y of the level. */
	public int minY() {
		return minY;
	}

	/** Highest y of the level (inclusive). */
	public int maxY() {
		return minY + height - 1;
	}

	/** Whether (x, z) is in this chunk. */
	public boolean contains(int x, int z) {
		return x - minX >>> 4 == 0 && z - minZ >>> 4 == 0;
	}

	/** Whether (x, y, z) is in this chunk and the level's height. */
	public boolean contains(int x, int y, int z) {
		return contains(x, z) && y >= minY && y - minY < height;
	}

	// ---- blocks

	/**
	 * The block for a reference: {@code minecraft:stone}, {@code minecraft:oak_stairs[facing=east,half=top]},
	 * {@code self}, {@code content:<name>}, {@code content:<name>[state=broken]}. Cached; throws for unknown blocks.
	 */
	public LevelBlock block(String reference) {
		return binding.palette.intern(reference);
	}

	/** Air (writing it carves). */
	public LevelBlock air() {
		return binding.palette.air();
	}

	public void set(int x, int y, int z, LevelBlock block) {
		int lx = x - minX, lz = z - minZ, ly = y - minY;
		if ((lx | lz) >>> 4 != 0 || ly < 0 || ly >= height) return;
		short previous = blocks[(ly << 8) | (lz << 4) | lx];
		blocks[(ly << 8) | (lz << 4) | lx] = (short) block.id;
		if (previous == 0) written++;
	}

	public void set(int x, int y, int z, String reference) {
		set(x, y, z, block(reference));
	}

	/** What this chunk holds at (x, y, z) so far (air outside it or where nothing was written). */
	public LevelBlock get(int x, int y, int z) {
		int lx = x - minX, lz = z - minZ, ly = y - minY;
		if ((lx | lz) >>> 4 != 0 || ly < 0 || ly >= height) return binding.palette.air();
		int id = blocks[(ly << 8) | (lz << 4) | lx];
		return id == 0 ? binding.palette.air() : binding.palette.byId(id);
	}

	/** Whether something other than air was written at (x, y, z). */
	public boolean solid(int x, int y, int z) {
		return !get(x, y, z).isAir();
	}

	/** Fills the box between two corners (inclusive), clipped to this chunk. */
	public void fill(int x0, int y0, int z0, int x1, int y1, int z1, LevelBlock block) {
		int ax = Math.max(Math.min(x0, x1), minX), bx = Math.min(Math.max(x0, x1), minX + 15);
		int az = Math.max(Math.min(z0, z1), minZ), bz = Math.min(Math.max(z0, z1), minZ + 15);
		int ay = Math.max(Math.min(y0, y1), minY), by = Math.min(Math.max(y0, y1), minY + height - 1);
		for (int y = ay; y <= by; y++) {
			for (int z = az; z <= bz; z++) {
				for (int x = ax; x <= bx; x++) set(x, y, z, block);
			}
		}
	}

	/** Fills column (x, z) from y0 to y1 (inclusive). */
	public void column(int x, int z, int y0, int y1, LevelBlock block) {
		if (!contains(x, z)) return;
		for (int y = Math.max(Math.min(y0, y1), minY); y <= Math.min(Math.max(y0, y1), minY + height - 1); y++) set(x, y, z, block);
	}

	/** Fills the whole chunk's layer at {@code y}. */
	public void layer(int y, LevelBlock block) {
		fill(minX, y, minZ, minX + 15, y, minZ + 15, block);
	}

	/** Highest y in column (x, z) written with something other than air, or {@code minY() - 1}. */
	public int top(int x, int z) {
		if (!contains(x, z)) return minY - 1;
		int lx = x - minX, lz = z - minZ;
		for (int ly = height - 1; ly >= 0; ly--) {
			int id = blocks[(ly << 8) | (lz << 4) | lx];
			if (id > LevelPalette.AIR && !binding.palette.byId(id).isAir()) return minY + ly;
		}
		return minY - 1;
	}

	// ---- containers and markers

	/** Places a container block filled from a vanilla loot table ({@code minecraft:chests/abandoned_mineshaft}). */
	public void container(int x, int y, int z, LevelBlock block, String lootTable) {
		if (!contains(x, y, z)) return;
		LevelLoots.checkTable(lootTable);
		set(x, y, z, block);
		containers.add(new Container(x, y, z, lootTable, null));
	}

	/** Places a container block filled with {@code loot}. */
	public void container(int x, int y, int z, LevelBlock block, LevelLoot loot) {
		if (!contains(x, y, z)) return;
		set(x, y, z, block);
		containers.add(new Container(x, y, z, null, loot));
	}

	/** An arrival point: where a traveller's feet land. {@code tag} names a kind ("entrance"); null is the default. */
	public void arrival(int x, int y, int z, @Nullable String tag) {
		marker(x, y, z, LevelMarker.ARRIVAL, tag == null ? "" : tag);
	}

	/** An entity ({@code minecraft:zombie}, {@code self}, {@code content:<name>}) placed when this chunk generates. */
	public void spawn(int x, int y, int z, String entity) {
		marker(x, y, z, LevelMarker.SPAWN, entity);
	}

	/** A named point ({@code kind}: a-z 0-9 _) behaviors find with {@code LevelMarkers.near}. */
	public void marker(int x, int y, int z, String kind, String value) {
		if (!contains(x, y, z)) return;
		if (markers.size() >= 4096) throw new IllegalArgumentException("A chunk holds at most 4096 markers");
		markers.add(new LevelMarker(x, y, z, markerKind(kind), value == null ? "" : value));
	}

	static String markerKind(String kind) {
		if (kind == null || !KIND.matcher(kind).matches()) throw new IllegalArgumentException("Marker kinds are 1-32 of a-z 0-9 _: " + kind);
		return kind;
	}

	// ---- pieces

	/**
	 * Stamps registered piece {@code id} with its lowest corner at (x, y, z) after mirroring along x (if {@code
	 * mirror}) and turning {@code rotation} quarter turns clockwise (0-3; 1 and 3 swap its x and z sizes). Only the
	 * part inside this chunk is written, so call it with the same arguments from every chunk the piece overlaps.
	 */
	public void piece(String id, int x, int y, int z, int rotation, boolean mirror) {
		LevelPieces.Frozen piece = binding.piece(id);
		int r = rotation & 3;
		boolean swap = (r & 1) == 1;
		int w = piece.sizeX(), d = piece.sizeZ();
		int wx = swap ? d : w, wz = swap ? w : d;
		int ax = Math.max(x, minX), bx = Math.min(x + wx - 1, minX + 15);
		int az = Math.max(z, minZ), bz = Math.min(z + wz - 1, minZ + 15);
		int ay = Math.max(y, minY), by = Math.min(y + piece.sizeY() - 1, minY + height - 1);
		if (ax > bx || az > bz || ay > by) return;
		LevelBlock[] palette = piece.palette(r, mirror, binding.palette);
		short[] cells = piece.cells();
		for (int wy = ay; wy <= by; wy++) {
			int py = wy - y;
			for (int wzz = az; wzz <= bz; wzz++) {
				for (int wxx = ax; wxx <= bx; wxx++) {
					int tx = wxx - x, tz = wzz - z;
					int sx, sz;
					switch (r) {
						case 0 -> { sx = tx; sz = tz; }
						case 1 -> { sx = tz; sz = d - 1 - tx; }
						case 2 -> { sx = w - 1 - tx; sz = d - 1 - tz; }
						default -> { sx = w - 1 - tz; sz = tx; }
					}
					if (mirror) sx = w - 1 - sx;
					int cell = cells[piece.index(sx, py, sz)];
					if (cell != 0) set(wxx, wy, wzz, palette[cell]);
				}
			}
		}
		for (LevelPiece.Container container : piece.containers()) {
			int[] at = transform(container.x(), container.z(), w, d, r, mirror);
			int px = x + at[0], py = y + container.y(), pz = z + at[1];
			if (contains(px, py, pz)) containers.add(new Container(px, py, pz, container.table(), container.loot()));
		}
		for (LevelMarker marker : piece.markers()) {
			int[] at = transform(marker.x(), marker.z(), w, d, r, mirror);
			int px = x + at[0], py = y + marker.y(), pz = z + at[1];
			if (contains(px, py, pz)) markers.add(new LevelMarker(px, py, pz, marker.kind(), marker.value()));
		}
	}

	/** Size of piece {@code id} along x, y, z after {@code rotation} quarter turns. */
	public int[] pieceSize(String id, int rotation) {
		LevelPieces.Frozen piece = binding.piece(id);
		boolean swap = (rotation & 1) == 1;
		return new int[] {swap ? piece.sizeZ() : piece.sizeX(), piece.sizeY(), swap ? piece.sizeX() : piece.sizeZ()};
	}

	/** Where a point (x, z) of a w x d piece lands after the mirror and rotation, relative to the lowest corner. */
	static int[] transform(int x, int z, int w, int d, int rotation, boolean mirror) {
		if (mirror) x = w - 1 - x;
		return switch (rotation & 3) {
			case 0 -> new int[] {x, z};
			case 1 -> new int[] {d - 1 - z, x};
			case 2 -> new int[] {w - 1 - x, d - 1 - z};
			default -> new int[] {z, w - 1 - x};
		};
	}

	// ---- helpers

	/** {@link LevelMemo#get} with this realm's seed. */
	public <T> T memo(long salt, int a, int b, LevelMemo.Compute<T> compute) {
		return LevelMemo.get(binding.seed, salt, a, b, compute);
	}

	/** Uniform [0, 1) at (x, z) for {@code salt} ({@link LevelNoise#random}). */
	public double random(int salt, int x, int z) {
		return LevelNoise.random(binding.seed, salt, x, z);
	}

	/** Uniform [0, 1) at (x, y, z) for {@code salt}. */
	public double random(int salt, int x, int y, int z) {
		return LevelNoise.random(binding.seed, salt, x, y, z);
	}

	// ---- engine

	int idAt(int lx, int ly, int lz) {
		return blocks[(ly << 8) | (lz << 4) | lx];
	}

	int height() {
		return height;
	}

	LevelBinding binding() {
		return binding;
	}
}
