package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

import java.util.Locale;

/**
 * The tree a mature sapling grows into, declared instead of drawn block by block: a trunk of an existing block, a canopy
 * of this plant's own leaves (its own texture, a real leaves block that decays when the trunk is cut), and optionally
 * fruit those leaves bear. The engine plans the shape (seeded per sapling), checks there is room, and places it.
 *
 * @param trunk     the trunk block: a block state ({@code minecraft:oak_log}, {@code minecraft:birch_log[axis=y]}) or
 *                  {@code content:<name>} of an existing generated block
 * @param minHeight trunk height range (2-16)
 * @param maxHeight (minHeight-16)
 * @param canopy    shape of the leaves
 * @param radius    canopy radius in blocks (1-4)
 * @param leaves    16x16 leaves texture (binary alpha: transparent pixels see through, like oak leaves)
 * @param fruit     fruit its leaves bear, or null
 */
public record DynamicTreeSpec(String trunk, int minHeight, int maxHeight, Canopy canopy, int radius,
		DynamicTextureSpec leaves, @Nullable DynamicFruitSpec fruit) {
	/** Canopy shapes. */
	public enum Canopy {
		/** Oak-like: two wide layers with ragged corners under two narrow ones. */
		BLOB,
		/** A ball of leaves around the trunk top. */
		ROUND,
		/** Spruce-like: narrow at the top, widening downwards along the trunk. */
		CONE,
		/** Acacia-like umbrella: a wide flat layer over a narrower cap. */
		FLAT;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Canopy parse(String value) {
			for (Canopy canopy : values()) if (canopy.serializedName().equalsIgnoreCase(value)) return canopy;
			throw new IllegalArgumentException("Unknown canopy '" + value + "' (blob, round, cone, flat)");
		}
	}

	public DynamicTreeSpec {
		trunk = trunk == null ? "" : trunk.strip();
		if (trunk.isEmpty()) ValidationProblems.report("A tree needs a trunk block (minecraft:oak_log or content:<name>)");
		if (minHeight < 2 || maxHeight > 16 || minHeight > maxHeight) ValidationProblems.report("Tree height must satisfy 2 <= min <= max <= 16");
		if (canopy == null) canopy = Canopy.BLOB;
		if (radius < 1 || radius > 4) ValidationProblems.report("Tree canopy radius must be 1-4");
		if (leaves == null) ValidationProblems.report("A tree needs its leaves texture");
		else leaves.requireDimensions(16, 16);
	}

	/** An oak-shaped tree 4-6 blocks tall with these leaves on the given trunk. */
	public static DynamicTreeSpec of(String trunk, DynamicTextureSpec leaves) {
		return new DynamicTreeSpec(trunk, 4, 6, Canopy.BLOB, 2, leaves, null);
	}

	public DynamicTreeSpec withHeight(int min, int max) {
		return new DynamicTreeSpec(trunk, min, max, canopy, radius, leaves, fruit);
	}

	public DynamicTreeSpec withCanopy(Canopy shape, int canopyRadius) {
		return new DynamicTreeSpec(trunk, minHeight, maxHeight, shape, canopyRadius, leaves, fruit);
	}

	public DynamicTreeSpec withFruit(DynamicFruitSpec value) {
		return new DynamicTreeSpec(trunk, minHeight, maxHeight, canopy, radius, leaves, value);
	}
}
