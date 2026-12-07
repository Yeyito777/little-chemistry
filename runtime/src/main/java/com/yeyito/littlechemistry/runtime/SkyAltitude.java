package com.yeyito.littlechemistry.runtime;

/**
 * How the host's world treats great heights, for engine code that depends on it (vehicle drag, weather fading out
 * high up). The default is vanilla: air is the same everywhere and there is no space. Little Chemistry supplies its
 * thinning atmosphere and space.
 */
public interface SkyAltitude {
	SkyAltitude VANILLA = new SkyAltitude() {
	};

	/** 0..1 from the edge of the atmosphere to space; 0 everywhere by default. */
	default double spaceProgress(double y) {
		return 0.0;
	}

	/** Relative air density (1 = normal air). */
	default double airDensity(double y) {
		return 1.0;
	}

	/** Whether {@code y} is above the dense atmosphere (vehicles may then move faster than at ground level). */
	default boolean thinAir(double y) {
		return false;
	}

	static SkyAltitude current() {
		return Holder.current;
	}

	static void provide(SkyAltitude altitude) {
		Holder.current = altitude == null ? VANILLA : altitude;
	}

	final class Holder {
		private static volatile SkyAltitude current = VANILLA;

		private Holder() {
		}
	}
}
