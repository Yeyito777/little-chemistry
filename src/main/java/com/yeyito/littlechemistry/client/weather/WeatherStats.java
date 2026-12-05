package com.yeyito.littlechemistry.client.weather;

import com.yeyito.littlechemistry.LittleChemistry;

import java.util.Locale;

/**
 * Opt-in client cost log for invented weather ({@code -Dlittlechemistry.weatherStats=true}): every 10 s the average
 * microseconds per frame spent drawing sky objects and precipitation and per tick on the weather tick, plus counts.
 */
final class WeatherStats {
	private static final boolean ENABLED = Boolean.getBoolean("littlechemistry.weatherStats");
	private long windowStart;
	private long tickNanos;
	private long ticks;
	private long skyNanos;
	private long precipitationNanos;
	private long frames;
	private long skyDraws;
	private long columns;

	void install() {
		windowStart = System.nanoTime();
	}

	static boolean enabled() {
		return ENABLED;
	}

	void tick(long nanos) {
		if (!ENABLED) return;
		tickNanos += nanos;
		ticks++;
		long now = System.nanoTime();
		if (now - windowStart < 10_000_000_000L) return;
		double perFrame = Math.max(1, frames);
		LittleChemistry.LOGGER.info(String.format(Locale.ROOT,
				"Weather cost: tick %.1f us, sky %.1f us/frame (%.1f draws), precipitation %.1f us/frame (%.0f columns), %d frames in %.1f s",
				tickNanos / 1000.0 / Math.max(1, ticks), skyNanos / 1000.0 / perFrame, skyDraws / perFrame,
				precipitationNanos / 1000.0 / perFrame, columns / perFrame, frames, (now - windowStart) / 1e9));
		windowStart = now;
		tickNanos = ticks = skyNanos = precipitationNanos = frames = skyDraws = columns = 0;
	}

	void frame() {
		if (ENABLED) frames++;
	}

	void sky(long nanos, int draws) {
		if (!ENABLED) return;
		skyNanos += nanos;
		skyDraws += draws;
	}

	void precipitation(long nanos, int columnCount) {
		if (!ENABLED) return;
		precipitationNanos += nanos;
		columns += columnCount;
	}
}
