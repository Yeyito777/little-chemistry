package com.yeyito.littlechemistry.dimension;

/**
 * The shape of a realm's land, each built on a vanilla noise preset (or a flat/void generator) with the realm's own
 * blocks.
 */
public enum DynamicTerrainStyle {
	/** Overworld-like hills, plains, mountains, valleys, and noise caves (y -64..320; sea level 63). */
	NORMAL("minecraft:overworld"),
	/** Towering amplified peaks and deep valleys. */
	AMPLIFIED("minecraft:amplified"),
	/** Islands floating in an open sky (y 0..256), no ground below. */
	FLOATING_ISLANDS("minecraft:floating_islands"),
	/** Underground only: dense rock with winding caves and a rock ceiling (y -64..128). */
	CAVES("minecraft:caves"),
	/** Huge open caverns between a floor and a ceiling, with a fluid sea (nether-like, y 0..128). */
	CAVERNS("minecraft:nether"),
	/** A deep world ocean with scattered islands (overworld noise drowned below a high sea level). */
	OCEAN("minecraft:overworld"),
	/** Floating islands of the End's kind in a void: a main island near 0,0 and many small ones far out. */
	VOID_ISLANDS("minecraft:end"),
	/** Flat layers (superflat). */
	FLAT(null),
	/** Empty void; travellers arrive on a platform. */
	VOID(null),
	/** Every chunk comes from the content's own level generator code (see {@code levelgen.md}). */
	GENERATED(null);

	private final String preset;

	DynamicTerrainStyle(String preset) {
		this.preset = preset;
	}

	/** The vanilla noise settings preset this style starts from, or null for flat/void. */
	public String preset() {
		return preset;
	}

	public boolean noise() {
		return preset != null;
	}

	/** Default sea level of the style. */
	public int defaultSeaLevel() {
		return switch (this) {
			case NORMAL, AMPLIFIED -> 63;
			case OCEAN -> 118;
			case CAVES, CAVERNS -> 32;
			case FLOATING_ISLANDS, VOID_ISLANDS, FLAT, VOID, GENERATED -> -64;
		};
	}

	/** Whether the style's world is enclosed by rock (no open sky). */
	public boolean enclosed() {
		return this == CAVES || this == CAVERNS;
	}
}
