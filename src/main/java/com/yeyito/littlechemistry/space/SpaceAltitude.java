package com.yeyito.littlechemistry.space;

/**
 * The altitude model shared by the server (space advancement, thin-air physics, movement checks) and the client (sky,
 * planet, fog). Pure arithmetic so it can be unit tested and so both sides agree exactly.
 */
public final class SpaceAltitude {
	/** Space begins here; reaching it in the overworld is the goal of a playthrough. */
	public static final double SPACE_Y = 1_000_000.0;
	/** The overworld build top: the atmosphere gradient and the relaxed movement rules start above it. */
	public static final double ATMOSPHERE_START_Y = 320.0;
	/** The planet's surface sits at sea level; altitudes on the planet are measured from here. */
	public static final double SURFACE_Y = 63.0;
	/**
	 * Planet radius in blocks. Equal to the height of space, so at y = 1,000,000 the planet fills a 60-degree disc below
	 * the player and the horizon dips steadily all the way up (2.5 degrees at 1k, 8 at 10k, 25 at 100k).
	 */
	public static final double PLANET_RADIUS = 1_000_000.0;
	/** Curve knee in blocks: below it the gradient is roughly linear, above it logarithmic. */
	private static final double CURVE_KNEE = 2_000.0;
	/** Scale height of the thinning air that slows vertical motion; drag is about 1/e weaker every this many blocks. */
	public static final double DRAG_SCALE_HEIGHT = 6_000.0;

	private SpaceAltitude() {
	}

	/**
	 * Smooth 0..1 progress from the build top to space. Logarithmic, so the sky keeps changing noticeably all the way up
	 * instead of only near the end: about 0.05 at y=1k, 0.28 at 10k, 0.63 at 100k, 0.89 at 500k, and 1 at space.
	 */
	public static double progress(double y) {
		if (!(y > ATMOSPHERE_START_Y)) return 0.0;
		if (y >= SPACE_Y) return 1.0;
		double above = y - ATMOSPHERE_START_Y;
		return Math.log1p(above / CURVE_KNEE) / Math.log1p((SPACE_Y - ATMOSPHERE_START_Y) / CURVE_KNEE);
	}

	public static boolean inSpace(double y) {
		return y >= SPACE_Y;
	}

	/** Whether a player earns "Reach Space": the overworld only, and spectators (who fly through anything) never do. */
	public static boolean reachesSpace(boolean overworld, double y, boolean spectator) {
		return overworld && !spectator && inSpace(y);
	}

	/** Camera height above the planet's surface in planet radii (the unit the planet shader works in). */
	public static double planetAltitude(double y) {
		return Math.max(0.0, y - SURFACE_Y) / PLANET_RADIUS;
	}

	/** Angular radius in degrees of the planet seen from height {@code y}: 90 on the ground, 30 at y = 1,000,000. */
	public static double planetAngularRadiusDegrees(double y) {
		double h = planetAltitude(y);
		return Math.toDegrees(Math.asin(1.0 / (1.0 + h)));
	}

	/**
	 * Relative air density for drag: 1 up to the build top, then falling off exponentially, so anything that keeps
	 * accelerating upward builds real speed instead of hitting the vanilla terminal velocity of about 4 blocks per tick.
	 */
	public static double airDensity(double y) {
		if (!(y > ATMOSPHERE_START_Y)) return 1.0;
		return Math.exp(-(y - ATMOSPHERE_START_Y) / DRAG_SCALE_HEIGHT);
	}

	/** A vanilla drag multiplier (e.g. 0.98 per tick) weakened by the thin air at {@code y}. */
	public static float thinAirFriction(float friction, double y) {
		double density = airDensity(y);
		if (density >= 1.0) return friction;
		return (float) (1.0 - (1.0 - friction) * density);
	}

	/** Smoothstep between two edges, clamped. */
	public static double smoothstep(double edge0, double edge1, double x) {
		double t = Math.clamp((x - edge0) / (edge1 - edge0), 0.0, 1.0);
		return t * t * (3.0 - 2.0 * t);
	}
}
