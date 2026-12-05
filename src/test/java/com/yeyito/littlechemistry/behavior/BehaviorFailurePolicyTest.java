package com.yeyito.littlechemistry.behavior;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BehaviorFailurePolicyTest {
	/** One failing call must not switch content off; only a burst does, and only once. */
	@Test
	void callbacksSwitchOffOnlyAfterABurst() {
		DynamicBehaviorRegistry.Failures failures = new DynamicBehaviorRegistry.Failures();
		long now = 0;
		for (int index = 0; index < 39; index++) assertFalse(failures.record(now += 1_000_000L));
		assertFalse(failures.disabled);
		assertTrue(failures.record(now += 1_000_000L));
		assertTrue(failures.disabled);
		assertFalse(failures.record(now + 1_000_000L));
	}

	@Test
	void spreadOutFailuresNeverSwitchOff() {
		DynamicBehaviorRegistry.Failures failures = new DynamicBehaviorRegistry.Failures();
		long now = 0;
		for (int index = 0; index < 500; index++) assertFalse(failures.record(now += 1_000_000_000L));
		assertFalse(failures.disabled);
	}
}
