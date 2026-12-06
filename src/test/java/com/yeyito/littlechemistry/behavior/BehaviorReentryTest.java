package com.yeyito.littlechemistry.behavior;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BehaviorReentryTest {
	@Test
	void aCallbackMayNotReenterItselfPastItsDepth() {
		DynamicBehaviorRegistry.Reentry reentry = new DynamicBehaviorRegistry.Reentry();
		assertTrue(reentry.enter("pick|drops", 1));
		assertFalse(reentry.enter("pick|drops", 1), "a re-roll from inside the tool's own drops is the plain roll");
		assertTrue(reentry.enter("other|drops", 1), "other content is independent");
		reentry.exit("pick|drops");
		assertTrue(reentry.enter("pick|drops", 1), "after the call returns the next break runs the hook again");
	}

	@Test
	void deeperLimitsCountEachLevel() {
		DynamicBehaviorRegistry.Reentry reentry = new DynamicBehaviorRegistry.Reentry();
		for (int i = 0; i < DynamicBehaviorRegistry.MAX_REENTRY; i++) assertTrue(reentry.enter("k", DynamicBehaviorRegistry.MAX_REENTRY));
		assertFalse(reentry.enter("k", DynamicBehaviorRegistry.MAX_REENTRY));
		reentry.exit("k");
		assertTrue(reentry.enter("k", DynamicBehaviorRegistry.MAX_REENTRY));
	}
}
