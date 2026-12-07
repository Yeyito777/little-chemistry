package com.yeyito.littlechemistry.transport;

/** What a port or conduit carries. Energy is one shared unit, "charge". */
public enum DynamicTransportMedium {
	ENERGY("energy"),
	FLUID("fluid"),
	ITEM("item");

	private final String serializedName;

	DynamicTransportMedium(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public static DynamicTransportMedium parse(String value) {
		for (DynamicTransportMedium medium : values()) if (medium.serializedName.equals(value)) return medium;
		throw new IllegalArgumentException("Unknown transport medium: " + value);
	}
}
