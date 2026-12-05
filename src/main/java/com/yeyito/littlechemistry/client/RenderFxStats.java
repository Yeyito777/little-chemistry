package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.client.Minecraft;

/**
 * Opt-in frame-cost log for render effects (environment variable {@code LC_RENDERFX_STATS}): every 5 s, the frame
 * rate, beam/trail setup and vertex time per frame, glow passes per frame, and animation uploads per tick.
 */
final class RenderFxStats {
	static final boolean ENABLED = System.getenv("LC_RENDERFX_STATS") != null;
	private static long setupNanos;
	private static long setupMax;
	private static long emitNanos;
	private static long glowNanos;
	private static long glowPasses;
	private static long frames;
	private static long quads;
	private static long uploads;
	private static long uploadNanos;
	private static long ticks;

	private RenderFxStats() {
	}

	static void frame(long nanos, int frameQuads) {
		if (!ENABLED) return;
		setupNanos += nanos;
		setupMax = Math.max(setupMax, nanos);
		quads += frameQuads;
		frames++;
	}

	static void emit(long nanos) {
		if (ENABLED) emitNanos += nanos;
	}

	static void glow(long nanos) {
		if (!ENABLED) return;
		glowNanos += nanos;
		glowPasses++;
	}

	static void tick(Minecraft client, int tickUploads, long nanos) {
		if (!ENABLED) return;
		uploads += tickUploads;
		uploadNanos += nanos;
		if (++ticks < 100) return;
		long f = Math.max(1, frames);
		LittleChemistry.LOGGER.info("[renderfx-stats] fps {} | beams {} trails {} | per frame: setup {} us (max {} us), "
						+ "vertices {} us, {} quads, {} glow passes {} us | per tick: {} texture uploads {} us",
				client.getFps(), RenderFxBeams.activeBeams(), RenderFxBeams.activeTrails(), setupNanos / f / 1000, setupMax / 1000,
				emitNanos / f / 1000, quads / f, String.format(java.util.Locale.ROOT, "%.1f", glowPasses / (double) f),
				glowNanos / f / 1000, String.format(java.util.Locale.ROOT, "%.2f", uploads / (double) ticks),
				uploadNanos / ticks / 1000);
		setupNanos = setupMax = emitNanos = glowNanos = glowPasses = frames = quads = uploads = uploadNanos = ticks = 0;
	}
}
