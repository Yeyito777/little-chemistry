package com.yeyito.littlechemistry.levelgen;

import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Registered pieces: frozen copies with their palette resolved, and the per-transform palettes. */
final class LevelPieces {
	private LevelPieces() {
	}

	record Frozen(String id, int sizeX, int sizeY, int sizeZ, short[] cells, LevelBlock[] palette,
			List<LevelPiece.Container> containers, List<LevelMarker> markers, AtomicReferenceArray<LevelBlock[]> transforms) {
		int index(int x, int y, int z) {
			return (y * sizeZ + z) * sizeX + x;
		}

		/** The palette for a transform (rotation 0-3, mirror), built once. */
		LevelBlock[] palette(int rotation, boolean mirror, LevelPalette owner) {
			int transform = (rotation & 3) | (mirror ? 4 : 0);
			LevelBlock[] known = transforms.get(transform);
			if (known != null) return known;
			LevelBlock[] result = new LevelBlock[palette.length];
			for (int index = 1; index < palette.length; index++) result[index] = owner.transformed(palette[index], rotation, mirror);
			transforms.compareAndSet(transform, null, result);
			return transforms.get(transform);
		}
	}

	static Frozen freeze(String id, LevelPiece piece, LevelPalette palette) {
		LevelBlock[] blocks = new LevelBlock[piece.palette.size()];
		for (int index = 1; index < blocks.length; index++) {
			String reference = piece.palette.get(index);
			try {
				blocks[index] = palette.intern(reference);
			} catch (IllegalArgumentException invalid) {
				throw new IllegalArgumentException("Piece " + id + ": " + invalid.getMessage(), invalid);
			}
		}
		for (LevelPiece.Container container : piece.containers) {
			if (container.table() != null) LevelLoots.checkTable(container.table());
			if (container.loot() != null) LevelLoots.checkItems(container.loot());
		}
		AtomicReferenceArray<LevelBlock[]> transforms = new AtomicReferenceArray<>(8);
		transforms.set(0, blocks);
		return new Frozen(id, piece.sizeX, piece.sizeY, piece.sizeZ, piece.cells.clone(), blocks, List.copyOf(piece.containers),
				List.copyOf(piece.markers), transforms);
	}
}
