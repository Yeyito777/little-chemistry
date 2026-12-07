package com.yeyito.littlechemistry.levelgen;

import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;

/** What {@link LevelGenerator#setup} can do: read the seed and height, and register pieces by id. */
public final class LevelSetup {
	private static final Pattern ID = Pattern.compile("[a-z0-9_./-]{1,64}");
	static final long MAX_TOTAL_CELLS = 16_777_216L;

	private final long seed;
	private final int minY;
	private final int maxY;
	private final LevelPalette palette;
	private final Map<String, LevelPieces.Frozen> pieces;
	private final Function<String, LevelPiece> templates;
	private long cells;

	LevelSetup(long seed, int minY, int maxY, LevelPalette palette, Map<String, LevelPieces.Frozen> pieces,
			Function<String, LevelPiece> templates) {
		this.seed = seed;
		this.minY = minY;
		this.maxY = maxY;
		this.palette = palette;
		this.pieces = pieces;
		this.templates = templates;
	}

	public long seed() {
		return seed;
	}

	/** Lowest y of the level. */
	public int minY() {
		return minY;
	}

	/** Highest y of the level (inclusive). */
	public int maxY() {
		return maxY;
	}

	/** Registers {@code piece} as {@code id} (lowercase letters, digits, {@code _./-}); later changes to it are ignored. */
	public void piece(String id, LevelPiece piece) {
		if (id == null || !ID.matcher(id).matches()) {
			throw new IllegalArgumentException("Piece ids are 1-64 of a-z 0-9 _ . / -: " + id);
		}
		if (pieces.containsKey(id)) throw new IllegalArgumentException("Two pieces share the id " + id);
		if (pieces.size() >= 512) throw new IllegalArgumentException("A level registers at most 512 pieces");
		cells += piece.cells.length;
		if (cells > MAX_TOTAL_CELLS) {
			throw new IllegalArgumentException("A level's pieces hold at most " + MAX_TOTAL_CELLS + " cells in total");
		}
		pieces.put(id, LevelPieces.freeze(id, piece, palette));
	}

	/**
	 * Registers a vanilla structure template as a piece ({@code minecraft:village/plains/houses/plains_small_house_1},
	 * {@code minecraft:igloo/top}, ...): its blocks (structure voids left unset) and its chests' loot tables.
	 */
	public void structure(String id, String template) {
		piece(id, templates.apply(template));
	}

	/** A registered piece's size along x, y, z (before rotation). */
	public int[] size(String id) {
		LevelPieces.Frozen piece = pieces.get(id);
		if (piece == null) throw new IllegalArgumentException("No piece " + id);
		return new int[] {piece.sizeX(), piece.sizeY(), piece.sizeZ()};
	}
}
