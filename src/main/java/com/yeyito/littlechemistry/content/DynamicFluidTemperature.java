package com.yeyito.littlechemistry.content;

/** How a generated fluid treats what touches it, beyond its own damage. */
public enum DynamicFluidTemperature {
	/** Freezes entities inside like powder snow and puts out fire. */
	COLD("cold"),
	/** No temperature effect. */
	NORMAL("normal"),
	/** Sets entities inside on fire, lights flammable blocks nearby like lava, and glows hot. */
	HOT("hot");

	private final String serializedName;

	DynamicFluidTemperature(String serializedName) {
		this.serializedName = serializedName;
	}

	public String serializedName() {
		return serializedName;
	}

	public static DynamicFluidTemperature parse(String value) {
		for (DynamicFluidTemperature temperature : values()) {
			if (temperature.serializedName.equals(value)) return temperature;
		}
		throw new IllegalArgumentException("Unknown fluid temperature: " + value);
	}
}
