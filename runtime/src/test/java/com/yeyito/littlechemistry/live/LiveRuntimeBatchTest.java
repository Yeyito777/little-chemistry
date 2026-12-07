package com.yeyito.littlechemistry.live;

import com.yeyito.littlechemistry.behavior.LiveFeature;
import com.yeyito.littlechemistry.livefixture.HookFixtures;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A catalog's worth of features is enabled with one patch per hooked class, not one per feature. */
class LiveRuntimeBatchTest {
	@BeforeEach
	void treatTestThreadAsServerThread() {
		LiveHooks.setServerThread(Thread.currentThread());
	}

	@AfterEach
	void disableAll() {
		LiveRuntime.reconcile(LiveRuntime.Side.SERVER, Map.of());
	}

	@Test
	void manyFeaturesHookingOneClassPatchItOnce() {
		HookFixtures fixture = new HookFixtures();
		assertEquals(5, fixture.add(2, 3));
		assertEquals("hi ann", fixture.greet("ann"));
		Map<String, LiveFeature> features = new LinkedHashMap<>();
		features.put("batch_add", live -> live.hook(HookFixtures.class.getName(), "add").before(call -> call.cancel(7)));
		features.put("batch_greet", live -> live.hook(HookFixtures.class.getName(), "greet")
				.after(call -> call.setReturnValue(call.<String>returnValue() + "!")));
		features.put("batch_flag", live -> live.hook(HookFixtures.class.getName(), "flag")
				.after(call -> call.setReturnValue(Boolean.TRUE)));
		long retransformed = HookManager.retransformedClasses();

		LiveRuntime.reconcile(LiveRuntime.Side.SERVER, features);

		assertEquals(retransformed + 1, HookManager.retransformedClasses());
		assertEquals(7, fixture.add(2, 3));
		assertEquals("hi ann!", fixture.greet("ann"));
		assertEquals(true, fixture.flag());
		assertEquals(3, LiveRuntime.enabledContexts().size());

		LiveRuntime.reconcile(LiveRuntime.Side.SERVER, Map.of());
		assertEquals(5, fixture.add(2, 3));
		assertEquals("hi ann", fixture.greet("ann"));
		assertEquals(false, fixture.flag());
	}

	@Test
	void aFeatureThatThrowsInEnableFailsAloneInABatch() {
		HookFixtures fixture = new HookFixtures();
		Map<String, LiveFeature> features = new LinkedHashMap<>();
		features.put("batch_ok", live -> live.hook(HookFixtures.class.getName(), "add").before(call -> call.cancel(9)));
		features.put("batch_broken", live -> {
			live.hook(HookFixtures.class.getName(), "greet").before(call -> call.cancel("broken"));
			throw new IllegalStateException("boom");
		});

		LiveRuntime.reconcile(LiveRuntime.Side.SERVER, features);

		assertEquals(9, fixture.add(2, 3));
		assertEquals("hi bob", fixture.greet("bob"));
		assertEquals(1, LiveRuntime.enabledContexts().size());
		assertEquals("batch_ok", LiveRuntime.enabledContexts().getFirst().name());
	}
}
