package com.yeyito.littlechemistry.space;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SpaceMovementTest {
	@Test
	void fastClimbsAndFallsAreExempt() {
		assertTrue(SpaceMovement.exempt(0, 100, 0, 0, 600, 0));
		assertTrue(SpaceMovement.exempt(0, 900_000, 0, 0, 900_500, 0));
		assertTrue(SpaceMovement.exempt(0, 50_000, 0, 0, 49_500, 0));
		assertTrue(SpaceMovement.exempt(0, 50_000, 0, 300, 50_000, 0));
	}

	@Test
	void fastHorizontalMovesNearTheGroundAreStillChecked() {
		assertFalse(SpaceMovement.exempt(0, 70, 0, 50, 70, 0));
		assertFalse(SpaceMovement.exempt(0, 200, 0, 30, 400, 0));
		assertTrue(SpaceMovement.exempt(0, 70, 0, 6, 70, 8));
	}

	@Test
	void hoveringNearTheGroundStillCounts() {
		assertFalse(SpaceMovement.notHovering(100, 100));
		assertFalse(SpaceMovement.notHovering(100, 100.3));
		assertTrue(SpaceMovement.notHovering(100, 101));
		assertTrue(SpaceMovement.notHovering(5_000, 5_000));
	}
}
