package com.yeyito.littlechemistry.live;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps an exception that comes out of Little Chemistry code (the engine, a carrier, or generated behavior) during an
 * entity or block-entity tick from crashing the whole server or client. Vanilla turns any such exception into a crash
 * report; Dec 2026 a re-invented workstation's open menu threw out of the player tick and stopped the live server.
 * Exceptions with no Little Chemistry frame keep vanilla's crash, so unrelated faults are not hidden.
 */
public final class TickGuard {
	private static final long LOG_INTERVAL_NANOS = 60_000_000_000L;
	private static final Map<String, long[]> LAST_LOGGED = new ConcurrentHashMap<>();

	private TickGuard() {
	}

	/** The first Little Chemistry frame of the failure or its causes, or null when none is ours. */
	public static StackTraceElement ownFrame(Throwable failure) {
		int depth = 0;
		for (Throwable cause = failure; cause != null && depth < 8; cause = cause.getCause(), depth++) {
			for (StackTraceElement frame : cause.getStackTrace()) {
				if (isOwn(frame)) return frame;
			}
			if (cause.getCause() == cause) break;
		}
		return null;
	}

	static boolean isOwn(StackTraceElement frame) {
		String type = frame.getClassName();
		if (type.startsWith("com.yeyito.littlechemistry.mixin.")) return false;
		if (type.startsWith("com.yeyito.littlechemistry.") || type.equals("GeneratedBehaviorImpl")
				|| type.startsWith("GeneratedBehaviorImpl$")) {
			return true;
		}
		// Mixin handlers merged into game classes.
		String method = frame.getMethodName();
		return method.contains("littleChemistry$") || method.contains("little_chemistry$");
	}

	/**
	 * Decides what happens to a tick failure: returns normally when it was ours (logged at most once a minute per
	 * place, the tick is skipped), rethrows anything else unchanged.
	 */
	public static void handle(Throwable failure, String what) {
		StackTraceElement own = ownFrame(failure);
		if (own == null) {
			if (failure instanceof RuntimeException runtime) throw runtime;
			if (failure instanceof Error error) throw error;
			throw new IllegalStateException(failure);
		}
		if (failure instanceof VirtualMachineError fatal && !(failure instanceof StackOverflowError)) throw fatal;
		String key = failure.getClass().getName() + "@" + own;
		long now = System.nanoTime();
		long[] last = LAST_LOGGED.computeIfAbsent(key, ignored -> new long[] {now - LOG_INTERVAL_NANOS - 1, 0});
		boolean log;
		synchronized (last) {
			last[1]++;
			log = now - last[0] > LOG_INTERVAL_NANOS;
			if (log) last[0] = now;
		}
		if (log) {
			LiveLog.LOGGER.error("Skipped a failing {} tick instead of crashing (Little Chemistry fault at {}; {} times "
					+ "so far)", what, own, last[1], failure);
		}
	}
}
