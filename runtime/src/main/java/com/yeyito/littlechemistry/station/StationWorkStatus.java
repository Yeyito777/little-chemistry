package com.yeyito.littlechemistry.station;

import org.jspecify.annotations.Nullable;

/**
 * What a station's screen shows about its work, synced through menu data slots (16-bit each, so charge values travel
 * as two halves). {@code depthCap} is {@link StationProfile#UNCAPPED} for none; {@code requiredTier} is the tier an
 * over-cap result needs (-1 otherwise).
 */
public record StationWorkStatus(StationWorkMode mode, StationWork.State state, int tier, int depthCap, int outputDepth,
		int progress, int total, int requiredTier, long charge, long chargeCapacity, long chargePerTick) {
	/** Data slots one status takes. */
	public static final int SLOTS = 15;
	private static final int UNCAPPED_WIRE = 0x7FFF;

	/** Fraction of the current craft's work done, 0..1 (1 when nothing is needed). */
	public float fraction() {
		return total <= 0 ? (state == StationWork.State.DONE ? 1 : 0) : Math.min(1f, progress / (float) total);
	}

	public boolean capped() {
		return depthCap != StationProfile.UNCAPPED;
	}

	/** Encodes into {@link #SLOTS} 16-bit values; slot 0 is 0 when there is no status. */
	public static int[] encode(@Nullable StationWorkStatus status) {
		int[] values = new int[SLOTS];
		if (status == null) return values;
		values[0] = 1 + status.mode.ordinal() * 8 + status.state.ordinal();
		values[1] = clamp(status.tier);
		values[2] = status.depthCap == StationProfile.UNCAPPED ? UNCAPPED_WIRE : clamp(status.depthCap);
		values[3] = clamp(status.outputDepth);
		values[4] = clamp(status.progress);
		values[5] = clamp(status.total);
		values[6] = status.requiredTier < 0 ? 0xFFFF : clamp(status.requiredTier);
		split(values, 7, status.charge);
		split(values, 9, status.chargeCapacity);
		split(values, 11, status.chargePerTick);
		return values;
	}

	public static @Nullable StationWorkStatus decode(int[] values) {
		if (values.length < SLOTS || (values[0] & 0xFFFF) == 0) return null;
		int head = (values[0] & 0xFFFF) - 1;
		StationWorkMode[] modes = StationWorkMode.values();
		StationWork.State[] states = StationWork.State.values();
		int modeIndex = head / 8;
		int stateIndex = head % 8;
		if (modeIndex >= modes.length || stateIndex >= states.length) return null;
		int cap = values[2] & 0xFFFF;
		int requiredTier = values[6] & 0xFFFF;
		return new StationWorkStatus(modes[modeIndex], states[stateIndex], values[1] & 0xFFFF,
				cap == UNCAPPED_WIRE ? StationProfile.UNCAPPED : cap, values[3] & 0xFFFF, values[4] & 0xFFFF,
				values[5] & 0xFFFF, requiredTier == 0xFFFF ? -1 : requiredTier, join(values, 7), join(values, 9),
				join(values, 11));
	}

	private static int clamp(int value) {
		return Math.max(0, Math.min(0x7FFE, value));
	}

	/** Charge values up to 2^31-1 as two 16-bit halves. */
	private static void split(int[] values, int at, long value) {
		long clamped = Math.max(0, Math.min(Integer.MAX_VALUE, value));
		values[at] = (int) (clamped & 0xFFFF);
		values[at + 1] = (int) ((clamped >>> 16) & 0xFFFF);
	}

	private static long join(int[] values, int at) {
		return (values[at] & 0xFFFFL) | ((values[at + 1] & 0xFFFFL) << 16);
	}
}
