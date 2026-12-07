package com.yeyito.littlechemistry.levelgen;

/**
 * A point a level marks while generating: {@code arrival} (where travellers land; {@code value} is its tag or ""),
 * {@code spawn} (an entity placed when the chunk generates; {@code value} is its id), or any other kind the generator
 * names (props, rooms, exits) that behaviors can look up with {@link LevelMarkers}. Absolute block coordinates.
 */
public record LevelMarker(int x, int y, int z, String kind, String value) {
	public static final String ARRIVAL = "arrival";
	public static final String SPAWN = "spawn";
}
