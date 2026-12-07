package com.yeyito.littlechemistry.dimension;

/** Counters behind {@code /littlechemistry dimension stats}: arrivals, platforms built, portals lit, bench results. */
final class RealmStats {
	int arrivals;
	int platforms;
	int portalsLit;
	int portalsBuilt;
	long arrivalNanos;
	int travels;
	long travelNanos;
	/** Link exit checks: server ticks with any exits, and nanoseconds spent checking them. */
	long linkTicks;
	long linkNanos;
	String lastBench = "none yet (/littlechemistry dimension bench <realm> <chunks>)";

	String describe() {
		return "arrivals " + arrivals + " (avg " + (arrivals == 0 ? 0 : arrivalNanos / arrivals / 1000) + " us incl. chunk "
				+ "generation), platforms built " + platforms + ", portals lit " + portalsLit + ", return portals built "
				+ portalsBuilt + ", travels " + travels + " (avg " + (travels == 0 ? 0 : travelNanos / travels / 1000)
				+ " us), link checks " + (linkTicks == 0 ? 0 : linkNanos / linkTicks / 1000) + " us/tick over " + linkTicks
				+ " ticks; last bench: " + lastBench;
	}
}
