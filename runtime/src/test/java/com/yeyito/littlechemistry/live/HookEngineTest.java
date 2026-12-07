package com.yeyito.littlechemistry.live;

import com.yeyito.littlechemistry.livefixture.HookFixtures;
import com.yeyito.littlechemistry.livefixture.LateFixture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Attaches the real agent to the test JVM and patches live, already-loaded and not-yet-loaded classes. */
class HookEngineTest {
	private final List<TestOwner> owners = new ArrayList<>();

	static final class TestOwner implements HookOwner {
		final List<Throwable> failures = new ArrayList<>();
		boolean enabled = true;

		@Override
		public boolean enabled() {
			return enabled;
		}

		@Override
		public void reportFailure(HookTarget target, Throwable failure) {
			failures.add(failure);
		}
	}

	private TestOwner owner() {
		TestOwner owner = new TestOwner();
		owners.add(owner);
		return owner;
	}

	@org.junit.jupiter.api.BeforeEach
	void treatTestThreadAsServerThread() {
		LiveHooks.setServerThread(Thread.currentThread());
	}

	@AfterEach
	void detachAll() {
		owners.forEach(HookManager::detach);
		HookManager.flush();
	}

	private static String fixture() {
		return HookFixtures.class.getName();
	}

	private void hook(TestOwner owner, String className, String method, String descriptor, boolean before,
			HookHandler handler) {
		for (HookTarget target : HookManager.resolve(className, method, descriptor)) {
			HookManager.attach(target, before, owner, handler);
		}
		HookManager.flush();
	}

	@Test
	void cancelsAndRewritesArgumentsOfLoadedClass() {
		HookFixtures fixture = new HookFixtures();
		assertEquals(5, fixture.add(2, 3));
		TestOwner owner = owner();
		hook(owner, fixture(), "add", null, true, call -> {
			int left = call.arg(0);
			if (left == 100) call.cancel(-1);
			else call.setArg(1, 10);
		});
		assertEquals(12, fixture.add(2, 3));
		assertEquals(-1, fixture.add(100, 3));
		HookManager.detach(owner);
		HookManager.flush();
		assertEquals(5, fixture.add(2, 3));
	}

	@Test
	void republishingTheSameTargetsSwapsHandlersWithoutRetransforming() {
		HookFixtures fixture = new HookFixtures();
		TestOwner first = owner();
		hook(first, fixture(), "add", null, true, call -> call.cancel(1));
		assertEquals(1, fixture.add(2, 3));
		long retransformed = HookManager.retransformedClasses();

		HookManager.detach(first);
		TestOwner second = owner();
		hook(second, fixture(), "add", null, true, call -> call.cancel(2));

		assertEquals(2, fixture.add(2, 3));
		assertEquals(retransformed, HookManager.retransformedClasses());
		HookManager.detach(second);
		HookManager.flush();
		assertEquals(5, fixture.add(2, 3));
		assertEquals(retransformed + 1, HookManager.retransformedClasses());
	}

	@Test
	void suspendedThreadsSkipHandlers() {
		TestOwner owner = owner();
		hook(owner, fixture(), "add", null, true, call -> call.cancel(-7));
		HookFixtures fixture = new HookFixtures();
		assertEquals(-7, fixture.add(2, 3));
		LiveHooks.suspendOnThisThread();
		try {
			assertEquals(5, fixture.add(2, 3));
		} finally {
			LiveHooks.resumeOnThisThread();
		}
		assertEquals(-7, fixture.add(2, 3));
		HookManager.detach(owner);
	}

	@Test
	void afterHandlersReplaceReturnValuesOfEveryPrimitiveKind() {
		TestOwner owner = owner();
		hook(owner, fixture(), "scale", null, false, call -> call.setReturnValue(((Double) call.returnValue()) * 2));
		hook(owner, fixture(), "big", null, false, call -> call.setReturnValue(((Long) call.returnValue()) + 1));
		hook(owner, fixture(), "flag", null, false, call -> call.setReturnValue(!(Boolean) call.returnValue()));
		hook(owner, fixture(), "greet", null, false, call -> call.setReturnValue(call.returnValue() + "!"));
		assertEquals(3.0, HookFixtures.scale(1.5), 1e-9);
		assertEquals(Long.MAX_VALUE, new HookFixtures().big(Long.MAX_VALUE - 1, 'x'));
		assertEquals(true, new HookFixtures().flag());
		assertEquals("hi bob!", new HookFixtures().greet("bob"));
	}

	@Test
	void voidMethodsAndConstructorsRunHandlers() {
		AtomicInteger constructed = new AtomicInteger();
		TestOwner owner = owner();
		hook(owner, fixture(), "<init>", null, false, call -> constructed.incrementAndGet());
		hook(owner, fixture(), "bump", null, true, call -> call.cancel());
		HookFixtures fixture = new HookFixtures();
		fixture.bump();
		assertEquals(0, fixture.counter);
		assertEquals(1, constructed.get());
	}

	@Test
	void instrumentsClassesLoadedAfterTheHook() {
		TestOwner owner = owner();
		hook(owner, "com.yeyito.littlechemistry.livefixture.LateFixture", "value", null, true, call -> call.cancel(42));
		assertEquals(42, LateFixture.value());
	}

	@Test
	void failingHandlersAreReportedAndTheGameContinues() {
		TestOwner owner = owner();
		hook(owner, fixture(), "greet", null, true, call -> {
			throw new IllegalStateException("boom");
		});
		assertEquals("hi ann", new HookFixtures().greet("ann"));
		assertEquals(1, owner.failures.size());
	}

	@Test
	void disabledOwnersAreSkipped() {
		TestOwner owner = owner();
		hook(owner, fixture(), "greet", null, true, call -> call.cancel("nope"));
		owner.enabled = false;
		assertEquals("hi ann", new HookFixtures().greet("ann"));
	}

	@Test
	void backgroundThreadsSkipHandlersUnlessRegisteredForAnyThread() throws Exception {
		TestOwner owner = owner();
		hook(owner, fixture(), "greet", null, true, call -> call.cancel("hooked"));
		java.util.concurrent.atomic.AtomicReference<String> fromWorker = new java.util.concurrent.atomic.AtomicReference<>();
		Thread worker = new Thread(() -> fromWorker.set(new HookFixtures().greet("ann")));
		worker.start();
		worker.join();
		assertEquals("hi ann", fromWorker.get());
		assertEquals("hooked", new HookFixtures().greet("ann"));

		TestOwner everywhere = owner();
		for (HookTarget target : HookManager.resolve(fixture(), "add", null)) {
			HookManager.attach(target, true, everywhere, call -> call.cancel(7), true);
		}
		HookManager.flush();
		java.util.concurrent.atomic.AtomicInteger sum = new java.util.concurrent.atomic.AtomicInteger();
		Thread second = new Thread(() -> sum.set(new HookFixtures().add(1, 1)));
		second.start();
		second.join();
		assertEquals(7, sum.get());
	}

	@Test
	void unknownTargetsExplainThemselves() {
		IllegalArgumentException missingMethod = assertThrows(IllegalArgumentException.class,
				() -> HookManager.resolve(fixture(), "missing", null));
		assertTrue(missingMethod.getMessage().contains("declares no method named missing"));
		IllegalArgumentException inherited = assertThrows(IllegalArgumentException.class,
				() -> HookManager.resolve("com.yeyito.littlechemistry.livefixture.HookFixtureChild", "add", null));
		assertTrue(inherited.getMessage().contains("inherits it from " + fixture()), inherited.getMessage());
		IllegalArgumentException wrongDescriptor = assertThrows(IllegalArgumentException.class,
				() -> HookManager.resolve(fixture(), "add", "()V"));
		assertTrue(wrongDescriptor.getMessage().contains("(II)I"));
		assertThrows(IllegalArgumentException.class, () -> HookManager.resolve("no.such.Type", "x", null));
		assertThrows(IllegalArgumentException.class, () -> HookManager.resolve("java.lang.String", "length", null));
		assertNull(LiveHooks.slot(-1));
	}

	/** Wrong-typed results or arguments would throw ClassCastException inside the game method (a crash). */
	@Test
	void wrongTypedValuesKeepTheOriginalAndAreReported() {
		HookFixtures fixture = new HookFixtures();
		TestOwner owner = owner();
		hook(owner, fixture(), "greet", null, true, call -> {
			String name = call.arg(0);
			if (name.equals("cancel")) call.cancel(42);
			else if (name.equals("arg")) call.setArg(0, 7);
		});
		hook(owner, fixture(), "flag", null, true, call -> call.cancel("yes"));
		hook(owner, fixture(), "add", null, false, call -> call.setReturnValue(java.util.List.of()));
		assertEquals("hi cancel", fixture.greet("cancel"));
		assertEquals("hi arg", fixture.greet("arg"));
		assertEquals(false, fixture.flag());
		assertEquals(5, fixture.add(2, 3));
		assertEquals(4, owner.failures.size());
		for (Throwable failure : owner.failures) {
			assertTrue(failure instanceof ClassCastException, failure.toString());
			assertTrue(failure.getMessage().contains("is expected"), failure.getMessage());
		}
	}

	@Test
	void compatibleValuesStillPassIncludingLenientPrimitives() {
		HookFixtures fixture = new HookFixtures();
		TestOwner owner = owner();
		hook(owner, fixture(), "greet", null, true, call -> call.setArg(0, "there"));
		hook(owner, fixture(), "add", null, true, call -> call.cancel(7L));
		hook(owner, fixture(), "flag", null, false, call -> call.setReturnValue(1));
		assertEquals("hi there", fixture.greet("you"));
		assertEquals(7, fixture.add(1, 1));
		assertEquals(true, fixture.flag());
		assertTrue(owner.failures.isEmpty(), owner.failures.toString());
	}
}
