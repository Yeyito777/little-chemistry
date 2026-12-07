package com.yeyito.littlechemistry.content;

/** Built-in handling model a generated vehicle configures instead of coding its own physics. */
public enum DynamicVehicleMode {
	/** Wheels or legs: W/S drive and brake/reverse, A/D steer; sinks slowly in water unless it floats. */
	GROUND("ground", 1.0F, false),
	/** Floats at the waterline: W/S thrust, A/D turn; crawls on land. */
	BOAT("boat", 0.0F, true),
	/** A boat that can dive: Jump rises, Sprint dives, holds depth when fully under. */
	SUBMARINE("submarine", 0.0F, true),
	/** Fixed wing: W/S set the throttle, the pilot's view steers in the air, A/D steer on the ground. */
	PLANE("plane", 0.6F, true),
	/** VTOL, helicopter, balloon, drone: WASD move, Jump climbs, Sprint descends, faces where the pilot looks. */
	HOVER("hover", 0.6F, true);

	private final String serializedName;
	private final float defaultStepHeight;
	private final boolean defaultFloats;

	DynamicVehicleMode(String serializedName, float defaultStepHeight, boolean defaultFloats) {
		this.serializedName = serializedName;
		this.defaultStepHeight = defaultStepHeight;
		this.defaultFloats = defaultFloats;
	}

	public String serializedName() {
		return serializedName;
	}

	public float defaultStepHeight() {
		return defaultStepHeight;
	}

	public boolean defaultFloats() {
		return defaultFloats;
	}

	/** Aircraft are exempt from vanilla's "floating vehicle" kick. */
	public boolean flies() {
		return this == PLANE || this == HOVER;
	}

	public static DynamicVehicleMode parse(String value) {
		for (DynamicVehicleMode mode : values()) {
			if (mode.serializedName.equals(value)) return mode;
		}
		throw new IllegalArgumentException("Unknown vehicle mode: " + value);
	}
}
