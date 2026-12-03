package com.yeyito.littlechemistry.space;

/** Which client movements the server lets through for rockets; see {@code SpaceMovementCheckMixin}. */
public final class SpaceMovement {
	/** Vanilla's per-packet limit, as a squared distance in blocks. */
	static final double VANILLA_LIMIT_SQUARED = 100.0;
	/** A climb faster than this many blocks per tick is a launch, not hovering. */
	static final double CLIMB_PER_TICK = 0.5;

	private SpaceMovement() {
	}

	/** Whether the move from (x0,y0,z0) to (x1,y1,z1) skips vanilla's "moved too quickly" check. */
	public static boolean exempt(double x0, double y0, double z0, double x1, double y1, double z1) {
		if (y0 > SpaceAltitude.ATMOSPHERE_START_Y && y1 > SpaceAltitude.ATMOSPHERE_START_Y) return true;
		double dx = x1 - x0;
		double dz = z1 - z0;
		return dx * dx + dz * dz <= VANILLA_LIMIT_SQUARED;
	}

	/** Whether an airborne entity that moved from {@code previousY} to {@code y} should not count as floating. */
	public static boolean notHovering(double previousY, double y) {
		return y > SpaceAltitude.ATMOSPHERE_START_Y || y - previousY > CLIMB_PER_TICK;
	}
}
