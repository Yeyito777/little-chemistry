package com.yeyito.littlechemistry.worldgen;

/** Where a patch block sits. */
public enum DynamicNaturalPlacement {
	SURFACE("surface"),
	UNDERWATER("underwater"),
	CAVE_FLOOR("cave_floor"),
	CAVE_CEILING("cave_ceiling");

	private final String serializedName;

	DynamicNaturalPlacement(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public static DynamicNaturalPlacement parse(String value) {
		for (DynamicNaturalPlacement placement : values()) if (placement.serializedName.equals(value)) return placement;
		throw new IllegalArgumentException("Unknown patch placement: " + value);
	}
}
