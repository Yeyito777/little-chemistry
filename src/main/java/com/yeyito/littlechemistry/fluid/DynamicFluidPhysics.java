package com.yeyito.littlechemistry.fluid;

/**
 * Movement of a living entity inside a generated fluid, from the fluid's viscosity and density. Water-like numbers
 * (viscosity 0, density 1000) reproduce vanilla swimming: horizontal drag 0.8, a slow sink when fully submerged.
 */
public final class DynamicFluidPhysics {
	/** Average body density; water (1000) makes a submerged body sink at about vanilla's g/16. */
	public static final double BODY_DENSITY = 1060.0;

	private DynamicFluidPhysics() {
	}

	/** Fraction of velocity kept per tick horizontally: water 0.8, lava-like (0.6) 0.5, 1 nearly stops. */
	public static double horizontalDrag(float viscosity, boolean sprinting) {
		double drag = lerp(viscosity, 0.8, 0.3);
		return sprinting && viscosity < 0.3F ? Math.max(drag, 0.9 - viscosity) : drag;
	}

	/** Fraction of vertical velocity kept per tick, which also damps bobbing at a floating equilibrium. */
	public static double verticalDrag(float viscosity) {
		return lerp(viscosity, 0.8, 0.45);
	}

	/** Swimming acceleration from input, as vanilla's 0.02 in water. */
	public static float moveSpeed(float viscosity) {
		return (float) (0.02 * (1.0 - 0.6 * viscosity));
	}

	/** Upward speed added per tick while jump is held deep enough to swim; always beats {@link #MAX_SINK}. */
	public static double swimUp(float viscosity) {
		return 0.04 * (1.0 - 0.4 * viscosity);
	}

	/** Strongest pull down inside any fluid, as a fraction of gravity: lava's g/4, so swimming up always works. */
	public static final double MAX_SINK = 0.25;
	/**
	 * Strongest push up, as a fraction of gravity. Buoyancy in a very dense fluid (mercury is 13.5 times water) would
	 * otherwise build enough speed under the surface to launch a body out of it; capped, the body rises at a steady
	 * pace and settles floating at the surface.
	 */
	public static final double MAX_LIFT = 0.5;

	/**
	 * Net vertical acceleration (blocks/tick², up positive): gravity against buoyancy of the submerged part of the body.
	 * {@code submerged} is 0..1 of the body's height under the surface. A body sinks no faster than {@link #MAX_SINK}
	 * of gravity, as in lava, so even a fluid far lighter than a body can be swum out of, and is lifted no harder than
	 * {@link #MAX_LIFT}.
	 */
	public static double verticalAcceleration(double gravity, int density, double submerged) {
		double fraction = Math.max(0.0, Math.min(1.0, submerged));
		return gravity * Math.clamp(fraction * density / BODY_DENSITY - 1.0, -MAX_SINK, MAX_LIFT);
	}

	/** Current push scale, as vanilla's 0.014 for water and 0.0023 for lava. */
	public static double currentScale(float viscosity) {
		return lerp(viscosity, 0.014, 0.002);
	}

	private static double lerp(float t, double a, double b) {
		return a + (b - a) * t;
	}
}
