package com.yeyito.littlechemistry.worldgen;

/** Where a naturally spawning entity appears. */
public enum DynamicSpawnPlacement {
	SURFACE("surface"),
	CAVE("cave"),
	WATER("water"),
	AIR("air");

	private final String serializedName;

	DynamicSpawnPlacement(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public static DynamicSpawnPlacement parse(String value) {
		for (DynamicSpawnPlacement entry : values()) if (entry.serializedName.equals(value)) return entry;
		throw new IllegalArgumentException("Unknown DynamicSpawnPlacement: " + value);
	}
}
