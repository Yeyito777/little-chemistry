package com.yeyito.littlechemistry.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RenderFxBeamsTest {
	@Test
	void persistentBeamWaitsForItsStyle() {
		// A rope sent before the joining client's catalog synced: its style is unknown for a while.
		assertFalse(RenderFxBeams.ended(5, 0, 5, 0));
		assertFalse(RenderFxBeams.ended(200, 0, 200, 0));
		assertFalse(RenderFxBeams.ended(RenderFxBeams.STYLE_WAIT_TICKS, 0, RenderFxBeams.STYLE_WAIT_TICKS, 0));
		assertTrue(RenderFxBeams.ended(RenderFxBeams.STYLE_WAIT_TICKS + 1, 0, RenderFxBeams.STYLE_WAIT_TICKS + 1, 0));
	}

	@Test
	void timedBeamEndsAtItsDurationWithOrWithoutStyle() {
		assertFalse(RenderFxBeams.ended(14, 14, 0, 0));
		assertTrue(RenderFxBeams.ended(15, 14, 0, 0));
		assertTrue(RenderFxBeams.ended(15, 14, 15, 0));
	}

	@Test
	void missingEntityEndpointEndsTheBeam() {
		assertFalse(RenderFxBeams.ended(100, 0, 0, RenderFxBeams.LOST_TICKS));
		assertTrue(RenderFxBeams.ended(100, 0, 0, RenderFxBeams.LOST_TICKS + 1));
	}
}
