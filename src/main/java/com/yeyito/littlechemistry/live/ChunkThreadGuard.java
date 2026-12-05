package com.yeyito.littlechemistry.live;

import com.yeyito.littlechemistry.LittleChemistry;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Reports chunk mutations that happen where the game does not expect them. A server chunk may only be marked unsaved
 * on the server thread: the mark feeds {@code ChunkMap}'s unsynchronized eager-save set, and a write from another
 * thread corrupts it so a later chunk load crashes the server with
 * {@code ArrayIndexOutOfBoundsException: Index -1} in {@code LongLinkedOpenHashSet.add} (Dec 2026, two test servers).
 * The mixins hop such marks to the server thread; this class logs each distinct offending call site once, with its
 * stack, so the caller can be found and fixed.
 */
public final class ChunkThreadGuard {
	static final int MAX_REPORTED_SITES = 32;
	private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();
	private static final AtomicLong SUPPRESSED = new AtomicLong();
	private static final AtomicLong TOTAL = new AtomicLong();

	private ChunkThreadGuard() {
	}

	/** A server chunk was changed from a thread other than the server thread. */
	public static void offThread(String what, Object chunkPos) {
		report("Off-thread chunk mutation", what, chunkPos);
	}

	/** A chunk became unsaved while the server thread was walking the eager-save set (the add is deferred). */
	public static void duringEagerSave(Object chunkPos) {
		report("Chunk marked unsaved while saving chunks", "ChunkMap.setChunkUnsaved (applied after the save pass)", chunkPos);
	}

	/** How many guarded events were seen since start (for tests and diagnostics). */
	public static long total() {
		return TOTAL.get();
	}

	private static void report(String kind, String what, Object chunkPos) {
		TOTAL.incrementAndGet();
		Thread thread = Thread.currentThread();
		Throwable trace = new Throwable(kind + ": " + what + " at " + chunkPos + " on thread '" + thread.getName() + "'");
		String key = siteKey(kind, thread.getName(), trace.getStackTrace());
		if (REPORTED.size() < MAX_REPORTED_SITES && REPORTED.add(key)) {
			StackTraceElement own = callerFrame(trace.getStackTrace());
			LittleChemistry.LOGGER.error("{} ({}): {} at {} on thread '{}'. Caller: {}",
					kind, REPORTED.size(), what, chunkPos, thread.getName(), own == null ? "no Little Chemistry frame" : own,
					trace);
		} else {
			long suppressed = SUPPRESSED.incrementAndGet();
			if (Long.bitCount(suppressed) == 1 && suppressed >= 64) {
				LittleChemistry.LOGGER.error("{} repeated: {} more events from already reported call sites", kind, suppressed);
			}
		}
	}

	static boolean isOwn(StackTraceElement frame) {
		String type = frame.getClassName();
		if (type.startsWith("com.yeyito.littlechemistry.mixin.")) return false;
		if (type.startsWith("com.yeyito.littlechemistry.") || type.equals("GeneratedBehaviorImpl")
				|| type.startsWith("GeneratedBehaviorImpl$")) {
			return true;
		}
		String method = frame.getMethodName();
		return method.contains("littleChemistry$") || method.contains("little_chemistry$");
	}

	/** The first Little Chemistry or generated frame below the guard, or null when the caller is the game alone. */
	static StackTraceElement callerFrame(StackTraceElement[] frames) {
		for (StackTraceElement frame : frames) {
			if (frame.getClassName().equals(ChunkThreadGuard.class.getName())) continue;
			if (isOwn(frame) && !frame.getMethodName().contains("littleChemistry$")) return frame;
		}
		return null;
	}

	/** Groups reports by thread family (digits dropped) and the first frames below the guard itself. */
	static String siteKey(String kind, String threadName, StackTraceElement[] frames) {
		StringBuilder key = new StringBuilder(kind).append('|').append(threadName.replaceAll("\\d+", "#"));
		int taken = 0;
		for (StackTraceElement frame : frames) {
			String type = frame.getClassName();
			if (type.equals(ChunkThreadGuard.class.getName())) continue;
			String method = frame.getMethodName();
			if (method.contains("littleChemistry$")) continue;
			key.append('|').append(type).append('.').append(method).append(':').append(frame.getLineNumber());
			if (++taken == 12) break;
		}
		return key.toString();
	}
}
