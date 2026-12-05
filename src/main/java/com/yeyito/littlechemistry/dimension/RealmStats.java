package com.yeyito.littlechemistry.dimension;

/** Counters behind {@code /littlechemistry dimension stats}: arrivals, platforms built, portals lit, bench results. */
final class RealmStats {
	int arrivals;
	int platforms;
	int portalsLit;
	int portalsBuilt;
	long arrivalNanos;
	String lastBench = "none yet (/littlechemistry dimension bench <realm> <chunks>)";

	String describe() {
		return "arrivals " + arrivals + " (avg " + (arrivals == 0 ? 0 : arrivalNanos / arrivals / 1000) + " us incl. chunk "
				+ "generation), platforms built " + platforms + ", portals lit " + portalsLit + ", return portals built "
				+ portalsBuilt + "; last bench: " + lastBench;
	}
}
