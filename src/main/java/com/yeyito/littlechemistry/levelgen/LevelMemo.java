package com.yeyito.littlechemistry.levelgen;

import java.util.concurrent.atomic.AtomicLong;

/**
 * A bounded, thread-safe memo for expensive pure layout work that many chunks share (a region's room plan, a maze
 * block, a city district): {@code LevelMemo.get(seed, salt, regionX, regionZ, Plan::compute)} computes once and hands
 * every later chunk the same value. {@code compute} must be a pure function of its arguments (a static method
 * reference, capturing nothing): it may run more than once, and an entry may be dropped and recomputed at any time.
 * Values are shared between threads: never modify one after returning it.
 */
public final class LevelMemo {
	/** A pure computation of (seed, a, b). */
	@FunctionalInterface
	public interface Compute<T> {
		T compute(long seed, int a, int b);
	}

	private static final int SLOTS = 4096;
	private static final Entry[] TABLE = new Entry[SLOTS];
	static final AtomicLong HITS = new AtomicLong();
	static final AtomicLong MISSES = new AtomicLong();

	private record Entry(Class<?> kind, long seed, long salt, int a, int b, Object value) {
	}

	private LevelMemo() {
	}

	/** The value of {@code compute(seed, a, b)} for this {@code salt}, cached. */
	@SuppressWarnings("unchecked")
	public static <T> T get(long seed, long salt, int a, int b, Compute<T> compute) {
		Class<?> kind = compute.getClass();
		long hash = LevelNoise.mix(seed ^ LevelNoise.mix(salt ^ kind.hashCode() * 0x9E3779B97F4A7C15L)
				^ LevelNoise.mix(((long) a << 32) ^ (b & 0xFFFFFFFFL)));
		int slot = (int) (hash & (SLOTS - 1));
		Entry entry = TABLE[slot];
		if (entry != null && entry.kind == kind && entry.seed == seed && entry.salt == salt && entry.a == a && entry.b == b) {
			HITS.incrementAndGet();
			return (T) entry.value;
		}
		MISSES.incrementAndGet();
		T value = compute.compute(seed, a, b);
		// Racy but safe: entries are immutable records, so a reader sees a whole entry or an older one.
		TABLE[slot] = new Entry(kind, seed, salt, a, b, value);
		return value;
	}

	/** Drops every entry (a generator was replaced). */
	public static void clear() {
		java.util.Arrays.fill(TABLE, null);
	}
}
