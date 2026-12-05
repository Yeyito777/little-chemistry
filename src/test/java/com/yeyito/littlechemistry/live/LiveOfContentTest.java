package com.yeyito.littlechemistry.live;

import com.yeyito.littlechemistry.behavior.DynamicBehavior;
import com.yeyito.littlechemistry.behavior.LiveFeature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code Live.of}: content that is not a live feature reaches its own Live from ordinary callbacks. */
class LiveOfContentTest {
	private static final class BlockOnly implements DynamicBehavior {
	}

	@BeforeEach
	void treatTestThreadAsServerThread() {
		LiveHooks.setServerThread(Thread.currentThread());
	}

	@AfterEach
	void disableAll() {
		LiveRuntime.reconcile(LiveRuntime.Side.SERVER, Map.of());
	}

	@Test
	void blockOnlyContentGetsOneFacilitiesContextUntilItsBehaviorChanges() {
		BlockOnly behavior = new BlockOnly();
		LiveRuntime.reconcile(LiveRuntime.Side.SERVER, Map.of("frost_block", behavior));
		LiveFeatureContext live = (LiveFeatureContext) LiveRuntime.forContent("frost_block", behavior);
		assertSame(live, LiveRuntime.forContent("frost_block", behavior));
		assertTrue(live.enabled());
		assertTrue(LiveRuntime.status().get("frost_block").startsWith("callbacks only"));
		int[] ran = {0};
		live.schedule(0, () -> ran[0]++);
		live.serverTick(null);
		assertTrue(ran[0] == 1);
		assertThrows(IllegalStateException.class, () -> live.hook(Object.class, "toString"));
		assertThrows(IllegalStateException.class, () -> live.onServerTick(server -> { }));

		// Same singleton: kept. A new version: the old context ends and the next call makes a fresh one.
		LiveRuntime.reconcile(LiveRuntime.Side.SERVER, Map.of("frost_block", behavior));
		assertTrue(live.enabled());
		BlockOnly replaced = new BlockOnly();
		LiveRuntime.reconcile(LiveRuntime.Side.SERVER, Map.of("frost_block", replaced));
		assertFalse(live.enabled());
		assertNotSame(live, LiveRuntime.forContent("frost_block", replaced));

		LiveRuntime.reconcile(LiveRuntime.Side.SERVER, Map.of());
		assertThrows(IllegalArgumentException.class, () -> LiveRuntime.forContent("frost_block", null));
	}

	@Test
	void aLiveFeatureGetsItsOwnEnabledContext() {
		LiveFeature feature = live -> { };
		LiveRuntime.reconcile(LiveRuntime.Side.SERVER, Map.of("time_lamp", feature));
		Live live = LiveRuntime.forContent("time_lamp", feature);
		assertSame(LiveRuntime.context("time_lamp"), live);
		live.onServerTick(server -> { });
	}
}
