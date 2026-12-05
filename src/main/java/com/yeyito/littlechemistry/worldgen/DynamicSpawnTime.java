package com.yeyito.littlechemistry.worldgen;

/** Time of day a natural spawn may happen. */
public enum DynamicSpawnTime {
	ANY("any"),
	DAY("day"),
	NIGHT("night");

	private final String serializedName;

	DynamicSpawnTime(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public static DynamicSpawnTime parse(String value) {
		for (DynamicSpawnTime entry : values()) if (entry.serializedName.equals(value)) return entry;
		throw new IllegalArgumentException("Unknown DynamicSpawnTime: " + value);
	}
}
