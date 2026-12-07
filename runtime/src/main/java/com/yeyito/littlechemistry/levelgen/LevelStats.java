package com.yeyito.littlechemistry.levelgen;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Per-binding generation timing and failures. */
final class LevelStats {
	final AtomicLong chunks = new AtomicLong();
	final AtomicLong totalNanos = new AtomicLong();
	final AtomicLong maxNanos = new AtomicLong();
	final AtomicInteger failures = new AtomicInteger();
	final AtomicInteger fallbacks = new AtomicInteger();
	final AtomicInteger biomeFailures = new AtomicInteger();
	volatile long setupNanos;

	void chunk(long nanos) {
		chunks.incrementAndGet();
		totalNanos.addAndGet(nanos);
		maxNanos.accumulateAndGet(nanos, Math::max);
	}

	double averageMillis() {
		long count = chunks.get();
		return count == 0 ? 0 : totalNanos.get() / 1e6 / count;
	}

	double maxMillis() {
		return maxNanos.get() / 1e6;
	}

	String describe() {
		return String.format(java.util.Locale.ROOT, "%d chunks, %.2f ms average, %.2f ms max, setup %.1f ms, %d failures, "
				+ "%d fallback chunks", chunks.get(), averageMillis(), maxMillis(), setupNanos / 1e6, failures.get(),
				fallbacks.get());
	}
}
