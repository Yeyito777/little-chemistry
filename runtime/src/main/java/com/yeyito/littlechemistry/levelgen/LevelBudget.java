package com.yeyito.littlechemistry.levelgen;

/**
 * Time limit of generated level code. Every backward jump (loop iteration) in a generator's classes calls
 * {@link #tick()}, injected when the classes are loaded; about every 4096 ticks the running thread's deadline is
 * checked and a generator past it is stopped with {@link Exceeded}. Outside generation there is no deadline.
 */
public final class LevelBudget {
	private static final int CHECK_EVERY = 4096;
	/** Racy on purpose: an approximate shared countdown costs one decrement per tick. */
	private static int countdown = CHECK_EVERY;
	private static final ThreadLocal<long[]> DEADLINE = new ThreadLocal<>();

	private LevelBudget() {
	}

	/** Called by instrumented generator code. */
	public static void tick() {
		if (--countdown < 0) check();
	}

	private static void check() {
		countdown = CHECK_EVERY;
		long[] deadline = DEADLINE.get();
		if (deadline != null && deadline[0] != 0 && System.nanoTime() - deadline[0] > 0) {
			throw new Exceeded("ran past its time limit of " + deadline[1] / 1_000_000 + " ms");
		}
	}

	/** Runs {@code body} with a deadline {@code nanos} from now on this thread (nesting keeps the outer one). */
	static void within(long nanos, Runnable body) {
		long[] deadline = DEADLINE.get();
		if (deadline == null) {
			deadline = new long[2];
			DEADLINE.set(deadline);
		}
		if (deadline[0] != 0) {
			body.run();
			return;
		}
		deadline[0] = System.nanoTime() + nanos;
		if (deadline[0] == 0) deadline[0] = 1;
		deadline[1] = nanos;
		try {
			body.run();
		} finally {
			deadline[0] = 0;
		}
	}

	/** A generator ran out of time. An Error so that generated {@code catch (Exception e)} cannot swallow it. */
	public static final class Exceeded extends Error {
		Exceeded(String message) {
			super(message);
		}
	}
}
