package com.yeyito.littlechemistry.worldgen;

/** How a structure template meets the terrain. */
public enum DynamicStructurePlacement {
	SURFACE("surface"),
	BURIED("buried"),
	UNDERGROUND("underground"),
	UNDERWATER("underwater");

	private final String serializedName;

	DynamicStructurePlacement(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public static DynamicStructurePlacement parse(String value) {
		for (DynamicStructurePlacement placement : values()) if (placement.serializedName.equals(value)) return placement;
		throw new IllegalArgumentException("Unknown structure placement: " + value);
	}
}
