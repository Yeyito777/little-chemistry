package com.yeyito.littlechemistry.fluid;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicFluidPhysicsTest {
	private static final double GRAVITY = 0.08;

	@Test
	void waterLikeNumbersMatchVanillaSwimming() {
		assertEquals(0.8, DynamicFluidPhysics.horizontalDrag(0.0F, false), 1e-9);
		assertEquals(0.02F, DynamicFluidPhysics.moveSpeed(0.0F), 1e-6);
		// Fully submerged in water a body sinks slowly (vanilla: about g/16).
		double sink = DynamicFluidPhysics.verticalAcceleration(GRAVITY, 1000, 1.0);
		assertTrue(sink < 0 && sink > -GRAVITY / 10, "slow sink, was " + sink);
	}

	@Test
	void denseFluidsFloatBodiesAndViscosityDrags() {
		assertTrue(DynamicFluidPhysics.verticalAcceleration(GRAVITY, 7000, 1.0) > 0, "iron-dense fluid floats you");
		assertEquals(GRAVITY * DynamicFluidPhysics.MAX_LIFT, DynamicFluidPhysics.verticalAcceleration(GRAVITY, 13534, 1.0),
				1e-9, "mercury lifts no harder than the cap");
		assertTrue(DynamicFluidPhysics.verticalAcceleration(GRAVITY, 13534, 0.05) < 0, "floats with a sliver submerged");
		assertTrue(DynamicFluidPhysics.verticalAcceleration(GRAVITY, 13534, 0.1) > 0);
		// Rising from the bottom of a 4-deep mercury pool, a 1.8-tall body reaches the surface without being launched.
		double y = 0, velocity = 0, peak = 0;
		for (int tick = 0; tick < 200; tick++) {
			double submerged = Math.clamp((4.0 - y) / 1.8, 0.0, 1.0);
			double drag = submerged > 0 ? DynamicFluidPhysics.verticalDrag(0.15F) : 0.98;
			velocity = (velocity + (submerged > 0 ? DynamicFluidPhysics.verticalAcceleration(GRAVITY, 13534, submerged)
					: -GRAVITY)) * drag;
			y = Math.max(0, y + velocity);
			peak = Math.max(peak, y);
		}
		assertTrue(peak < 4.3, "at most a small hop past the surface, peak feet height " + peak);
		assertTrue(y > 3.5 && y < 4.0, "settles floating at the surface, feet at " + y);
		assertTrue(DynamicFluidPhysics.verticalAcceleration(GRAVITY, 7000, 0.1) < 0, "only a little submerged: still sinking");
		// Even a fluid far lighter than a body pulls down no harder than lava, and swimming up beats it.
		for (float viscosity : new float[] {0.0F, 0.5F, 1.0F}) {
			double sink = DynamicFluidPhysics.verticalAcceleration(GRAVITY, 50, 1.0);
			assertEquals(-GRAVITY * DynamicFluidPhysics.MAX_SINK, sink, 1e-9);
			assertTrue(sink + DynamicFluidPhysics.swimUp(viscosity) > 0, "can swim up at viscosity " + viscosity);
		}
		assertTrue(DynamicFluidPhysics.horizontalDrag(1.0F, false) < DynamicFluidPhysics.horizontalDrag(0.0F, false));
		assertTrue(DynamicFluidPhysics.moveSpeed(1.0F) < DynamicFluidPhysics.moveSpeed(0.0F));
		assertTrue(DynamicFluidPhysics.swimUp(1.0F) < DynamicFluidPhysics.swimUp(0.0F));
	}
}
