package com.yeyito.littlechemistry.space;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SpaceAltitudeTest {
	@Test
	void progressRunsFromBuildTopToSpace() {
		assertEquals(0.0, SpaceAltitude.progress(64));
		assertEquals(0.0, SpaceAltitude.progress(SpaceAltitude.ATMOSPHERE_START_Y));
		assertEquals(1.0, SpaceAltitude.progress(SpaceAltitude.SPACE_Y), 1e-12);
		assertEquals(1.0, SpaceAltitude.progress(5_000_000));
		assertEquals(0.0, SpaceAltitude.progress(Double.NaN));
	}

	@Test
	void progressIsLogarithmicSoEveryStageOfTheClimbShows() {
		// Just above the build top the change is gentle (the world still looks like Minecraft at 1k)...
		double previous = SpaceAltitude.progress(1_000);
		assertTrue(previous > 0.02 && previous < 0.1, "progress at 1k is " + previous);
		// ...and each tenfold climb after that still moves the curve a visible amount: it never stalls near the top.
		for (double y : new double[] {10_000, 100_000, 1_000_000}) {
			double t = SpaceAltitude.progress(y);
			assertTrue(t - previous > 0.1, "progress at " + y + " is " + t);
			previous = t;
		}
		assertTrue(SpaceAltitude.progress(100_000) < 0.8);
		assertTrue(SpaceAltitude.progress(500_000) > 0.85);
	}

	@Test
	void progressIsMonotonic() {
		double previous = -1;
		for (double y = 0; y <= 1_200_000; y += 997) {
			double t = SpaceAltitude.progress(y);
			assertTrue(t >= previous);
			previous = t;
		}
	}

	@Test
	void spaceStartsAtOneMillion() {
		assertFalse(SpaceAltitude.inSpace(999_999.9));
		assertTrue(SpaceAltitude.inSpace(1_000_000));
		assertEquals(30.0, SpaceAltitude.planetAngularRadiusDegrees(SpaceAltitude.PLANET_RADIUS + SpaceAltitude.SURFACE_Y), 0.01);
	}

	@Test
	void onlyOverworldNonSpectatorsReachSpace() {
		assertTrue(SpaceAltitude.reachesSpace(true, 1_000_000, false));
		assertTrue(SpaceAltitude.reachesSpace(true, 3_000_000, false));
		assertFalse(SpaceAltitude.reachesSpace(true, 999_000, false));
		assertFalse(SpaceAltitude.reachesSpace(false, 1_000_000, false));
		assertFalse(SpaceAltitude.reachesSpace(true, 1_000_000, true));
	}

	@Test
	void airThinsAboveTheBuildTopOnly() {
		assertEquals(1.0, SpaceAltitude.airDensity(64));
		assertEquals(1.0, SpaceAltitude.airDensity(SpaceAltitude.ATMOSPHERE_START_Y));
		assertTrue(SpaceAltitude.airDensity(6_000) < 0.4);
		assertTrue(SpaceAltitude.airDensity(100_000) < 1e-6);
		assertEquals(0.98F, SpaceAltitude.thinAirFriction(0.98F, 100));
		assertEquals(1.0F, SpaceAltitude.thinAirFriction(0.98F, 200_000), 1e-6F);
		float mid = SpaceAltitude.thinAirFriction(0.98F, 3_000);
		assertTrue(mid > 0.98F && mid < 1.0F);
	}
}
