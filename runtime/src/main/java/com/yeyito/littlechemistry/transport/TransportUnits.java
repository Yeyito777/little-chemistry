package com.yeyito.littlechemistry.transport;

/** Generated content speaks millibuckets; Fabric's transfer API counts droplets (81 per millibucket). */
public final class TransportUnits {
	public static final long DROPLETS_PER_MB = 81;
	public static final long BUCKET_MB = 1000;

	private TransportUnits() {
	}

	public static long toMb(long droplets) {
		return droplets / DROPLETS_PER_MB;
	}

	public static long toDroplets(long millibuckets) {
		return millibuckets * DROPLETS_PER_MB;
	}
}
