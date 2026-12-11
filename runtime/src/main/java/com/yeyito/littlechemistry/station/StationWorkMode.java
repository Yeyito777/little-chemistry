package com.yeyito.littlechemistry.station;

import java.util.Locale;

/**
 * How a station does the work of one craft. {@link #MANUAL}: a player must work it (hold a crank) and stopping pauses
 * it; {@link #POWERED}: it draws charge from the energy network while it works; {@link #AUTOMATED}: it works with no
 * player at all, fed and emptied by hoppers or pipes (and drawing charge when its profile asks for any).
 */
public enum StationWorkMode {
	MANUAL,
	POWERED,
	AUTOMATED;

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static StationWorkMode parse(String value) {
		if (value == null) throw new IllegalArgumentException("Station work mode is required");
		for (StationWorkMode mode : values()) if (mode.id().equals(value.trim().toLowerCase(Locale.ROOT))) return mode;
		throw new IllegalArgumentException("Station work mode must be manual, powered, or automated: " + value);
	}

	/** Whether a working tick needs charge from the station's buffer. */
	public boolean drawsCharge(long chargePerTick) {
		return chargePerTick > 0 && this != MANUAL;
	}
}
