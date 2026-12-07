package com.yeyito.littlechemistry.space;

import com.yeyito.littlechemistry.runtime.SkyAltitude;

/** Little Chemistry's thinning atmosphere and space, for engine code that depends on altitude. */
public final class SpaceSkyAltitude implements SkyAltitude {
	@Override
	public double spaceProgress(double y) {
		return SpaceAltitude.progress(y);
	}

	@Override
	public double airDensity(double y) {
		return SpaceAltitude.airDensity(y);
	}

	@Override
	public boolean thinAir(double y) {
		return y > SpaceAltitude.ATMOSPHERE_START_Y;
	}
}
