package com.yeyito.littlechemistry.levelgen;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A large authored piece (a lobby, a pool hall, a tower, a whole building) a level stamps across chunk borders with
 * {@link LevelCanvas#piece}. Build it in {@link LevelGenerator#setup} and register it with {@link LevelSetup#piece}:
 *
 * <pre>{@code
 * setup.piece("fountain", LevelPiece.size(9, 4, 9)
 *         .key('#', "minecraft:smooth_quartz").key('~', "minecraft:water").key('.', "minecraft:air")
 *         .layer(0, "#########", "#~~~~~~~#", ...)    // rows run along z, characters along x
 *         .fill(4, 1, 4, 4, 3, 4, "minecraft:quartz_pillar")
 *         .container(1, 1, 1, "minecraft:chest[facing=south]", "minecraft:chests/simple_dungeon")
 *         .arrival(4, 1, 2, "fountain"));
 * }</pre>
 *
 * Unset cells (and ' ' in layers) leave whatever the chunk already holds; set {@code minecraft:air} to carve. Sizes up to
 * 1024 per side and 4,194,304 cells per piece.
 */
public final class LevelPiece {
	public static final int MAX_SIDE = 1024;
	public static final int MAX_CELLS = 4_194_304;

	final int sizeX;
	final int sizeY;
	final int sizeZ;
	final List<String> palette = new ArrayList<>(List.of(""));
	final Map<String, Integer> paletteIndex = new HashMap<>();
	final Map<Character, String> keys = new HashMap<>();
	final short[] cells;
	final List<Container> containers = new ArrayList<>();
	final List<LevelMarker> markers = new ArrayList<>();

	record Container(int x, int y, int z, @Nullable String table, @Nullable LevelLoot loot) {
	}

	private LevelPiece(int sizeX, int sizeY, int sizeZ) {
		if (sizeX < 1 || sizeY < 1 || sizeZ < 1 || sizeX > MAX_SIDE || sizeY > MAX_SIDE || sizeZ > MAX_SIDE) {
			throw new IllegalArgumentException("A piece is 1-" + MAX_SIDE + " blocks per side, not " + sizeX + "x" + sizeY + "x" + sizeZ);
		}
		if ((long) sizeX * sizeY * sizeZ > MAX_CELLS) {
			throw new IllegalArgumentException("A piece has at most " + MAX_CELLS + " cells (" + sizeX + "x" + sizeY + "x" + sizeZ + ")");
		}
		this.sizeX = sizeX;
		this.sizeY = sizeY;
		this.sizeZ = sizeZ;
		this.cells = new short[sizeX * sizeY * sizeZ];
	}

	/** An empty piece {@code x} wide (east), {@code y} tall, {@code z} deep (south). */
	public static LevelPiece size(int x, int y, int z) {
		return new LevelPiece(x, y, z);
	}

	public int sizeX() {
		return sizeX;
	}

	public int sizeY() {
		return sizeY;
	}

	public int sizeZ() {
		return sizeZ;
	}

	/** Names a character for {@link #layer}. */
	public LevelPiece key(char symbol, String block) {
		if (symbol == ' ') throw new IllegalArgumentException("' ' means \"leave as is\" in piece layers; pick another key");
		keys.put(symbol, block);
		return this;
	}

	/**
	 * One horizontal layer at height {@code y}: {@code rows[z]} with one character per x, each a {@link #key}; ' '
	 * leaves the cell unset. Shorter rows and fewer rows leave the rest unset.
	 */
	public LevelPiece layer(int y, String... rows) {
		checkY(y);
		if (rows.length > sizeZ) throw new IllegalArgumentException("Layer " + y + " has " + rows.length + " rows; the piece is " + sizeZ + " deep");
		for (int z = 0; z < rows.length; z++) {
			String row = rows[z];
			if (row.length() > sizeX) {
				throw new IllegalArgumentException("Layer " + y + " row " + z + " is " + row.length() + " long; the piece is " + sizeX + " wide");
			}
			for (int x = 0; x < row.length(); x++) {
				char symbol = row.charAt(x);
				if (symbol == ' ') continue;
				String block = keys.get(symbol);
				if (block == null) throw new IllegalArgumentException("Layer " + y + " row " + z + " uses '" + symbol + "', which has no key");
				cells[index(x, y, z)] = paletteId(block);
			}
		}
		return this;
	}

	public LevelPiece set(int x, int y, int z, String block) {
		check(x, y, z);
		cells[index(x, y, z)] = paletteId(block);
		return this;
	}

	/** Fills the box between two corners (inclusive). */
	public LevelPiece fill(int x0, int y0, int z0, int x1, int y1, int z1, String block) {
		short id = paletteId(block);
		for (int y = Math.max(0, Math.min(y0, y1)); y <= Math.min(sizeY - 1, Math.max(y0, y1)); y++) {
			for (int z = Math.max(0, Math.min(z0, z1)); z <= Math.min(sizeZ - 1, Math.max(z0, z1)); z++) {
				for (int x = Math.max(0, Math.min(x0, x1)); x <= Math.min(sizeX - 1, Math.max(x0, x1)); x++) {
					cells[index(x, y, z)] = id;
				}
			}
		}
		return this;
	}

	/** A container block filled from a vanilla loot table ({@code minecraft:chests/simple_dungeon}). */
	public LevelPiece container(int x, int y, int z, String block, String lootTable) {
		set(x, y, z, block);
		containers.add(new Container(x, y, z, lootTable, null));
		return this;
	}

	/** A container block filled with {@code loot}. */
	public LevelPiece container(int x, int y, int z, String block, LevelLoot loot) {
		set(x, y, z, block);
		containers.add(new Container(x, y, z, null, loot));
		return this;
	}

	/** An arrival point (feet position) with a tag ("" or null: the default). */
	public LevelPiece arrival(int x, int y, int z, @Nullable String tag) {
		return marker(x, y, z, LevelMarker.ARRIVAL, tag == null ? "" : tag);
	}

	/** An entity placed when the chunk generates. */
	public LevelPiece spawn(int x, int y, int z, String entity) {
		return marker(x, y, z, LevelMarker.SPAWN, entity);
	}

	public LevelPiece marker(int x, int y, int z, String kind, String value) {
		check(x, y, z);
		markers.add(new LevelMarker(x, y, z, LevelCanvas.markerKind(kind), value == null ? "" : value));
		return this;
	}

	int index(int x, int y, int z) {
		return (y * sizeZ + z) * sizeX + x;
	}

	private short paletteId(String block) {
		if (block == null || block.isBlank()) throw new IllegalArgumentException("A piece block reference is empty");
		String reference = block.strip();
		Integer known = paletteIndex.get(reference);
		if (known != null) return known.shortValue();
		if (palette.size() >= Short.MAX_VALUE) throw new IllegalArgumentException("A piece uses at most 32766 different blocks");
		palette.add(reference);
		paletteIndex.put(reference, palette.size() - 1);
		return (short) (palette.size() - 1);
	}

	private void checkY(int y) {
		if (y < 0 || y >= sizeY) throw new IllegalArgumentException("y " + y + " is outside the piece (0-" + (sizeY - 1) + ")");
	}

	private void check(int x, int y, int z) {
		if (x < 0 || y < 0 || z < 0 || x >= sizeX || y >= sizeY || z >= sizeZ) {
			throw new IllegalArgumentException("(" + x + ", " + y + ", " + z + ") is outside the " + sizeX + "x" + sizeY + "x" + sizeZ + " piece");
		}
	}
}
