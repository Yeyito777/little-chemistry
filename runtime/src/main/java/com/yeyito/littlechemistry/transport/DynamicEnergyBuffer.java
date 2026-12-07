package com.yeyito.littlechemistry.transport;

/**
 * A block's charge buffer. {@code maxInput}/{@code maxOutput} bound what cables move through its ports per tick;
 * behavior adds and uses charge directly (a generator's output, a lamp's draw) up to the capacity.
 */
public record DynamicEnergyBuffer(long capacity, long maxInput, long maxOutput) {
	public static final long MAX_CAPACITY = 1_000_000_000L;

	public DynamicEnergyBuffer {
		if (capacity < 1 || capacity > MAX_CAPACITY) {
			throw new IllegalArgumentException("Energy capacity must be 1-" + MAX_CAPACITY + " charge");
		}
		if (maxInput < 0 || maxOutput < 0 || maxInput > capacity || maxOutput > capacity) {
			throw new IllegalArgumentException("Energy maxInput and maxOutput must be 0..capacity charge per tick");
		}
	}

	public static DynamicEnergyBuffer of(long capacity, long maxInput, long maxOutput) {
		return new DynamicEnergyBuffer(capacity, maxInput, maxOutput);
	}
}
