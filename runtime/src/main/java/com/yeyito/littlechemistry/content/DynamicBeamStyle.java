package com.yeyito.littlechemistry.content;

import org.jspecify.annotations.Nullable;

/**
 * A line-like effect owned by one content: a beam, electric arc, or rope between two endpoints that may follow entities
 * and blocks, or a ribbon trail behind a moving anchor. Behavior starts beams and trails by {@link #id()} through
 * {@code com.yeyito.littlechemistry.renderfx.DynamicBeams}; a trail with a {@link #trigger()} also draws by itself.
 * Every connected client draws it; nothing is simulated.
 *
 * <p>Start from {@link #beam}, {@link #arc}, {@link #rope} or {@link #trail} and refine with the {@code with...}
 * methods.</p>
 *
 * @param id           {@code [a-z][a-z0-9_]{0,31}}, unique within the content
 * @param kind         the shape
 * @param color        ARGB at the start (beams: the first endpoint; trails: the newest point)
 * @param endColor     ARGB at the end (beams: the second endpoint; trails: the oldest point, usually alpha 0)
 * @param width        width in blocks at the start (0.01-4)
 * @param endWidth     width in blocks at the end (0-4)
 * @param texture      optional strip texture (up to 64x64): u runs along the line, v across it; null draws a soft band
 * @param glow         full-bright with a soft halo twice as wide (lasers, magic, electricity); false is lit like the
 *                     world (ropes, chains)
 * @param wobble       sideways wander in blocks (0-4): beam waver, arc jaggedness, rope sway
 * @param wobbleSpeed  how fast it wanders (0-30 per second); arcs re-fork this many times a second
 * @param scroll       texture scroll along the line in blocks per second (-30..30)
 * @param segments     points along the line (1-64)
 * @param sag          rope droop at the middle in blocks (0-16)
 * @param durationTicks default lifetime when behavior starts it (1-6000; 0 = until stopped or an endpoint is gone)
 * @param fadeTicks    fade-in and fade-out time in ticks (0-200)
 * @param trailTicks   how long a trail point stays (2-100 ticks)
 * @param trigger      trails only: when it draws by itself
 */
public record DynamicBeamStyle(String id, DynamicBeamKind kind, int color, int endColor, float width, float endWidth,
		@Nullable DynamicTextureSpec texture, boolean glow, float wobble, float wobbleSpeed, float scroll, int segments,
		float sag, int durationTicks, int fadeTicks, int trailTicks, DynamicTrailTrigger trigger) {
	public static final int MAX_TEXTURE = 64;
	public static final int MAX_DURATION_TICKS = 6000;

	public DynamicBeamStyle {
		if (id == null || !id.matches("[a-z][a-z0-9_]{0,31}")) throw new IllegalArgumentException("Beam style id is invalid: " + id);
		if (kind == null) throw new IllegalArgumentException("Beam style " + id + " needs a kind");
		trigger = trigger == null ? DynamicTrailTrigger.NONE : trigger;
		check(id, "width", width, 0.01F, 4F);
		check(id, "endWidth", endWidth, 0F, 4F);
		check(id, "wobble", wobble, 0F, 4F);
		check(id, "wobbleSpeed", wobbleSpeed, 0F, 30F);
		check(id, "scroll", scroll, -30F, 30F);
		check(id, "sag", sag, 0F, 16F);
		if (segments < 1 || segments > 64) ValidationProblems.report("Beam style " + id + ": segments must be 1-64");
		if (durationTicks < 0 || durationTicks > MAX_DURATION_TICKS) {
			ValidationProblems.report("Beam style " + id + ": durationTicks must be 0-" + MAX_DURATION_TICKS);
		}
		if (fadeTicks < 0 || fadeTicks > 200) ValidationProblems.report("Beam style " + id + ": fadeTicks must be 0-200");
		if (trailTicks < 2 || trailTicks > 100) ValidationProblems.report("Beam style " + id + ": trailTicks must be 2-100");
		if (kind != DynamicBeamKind.TRAIL && trigger != DynamicTrailTrigger.NONE) {
			ValidationProblems.report("Beam style " + id + ": only trails have a trigger");
		}
		if (texture != null && (texture.width() > MAX_TEXTURE || texture.height() > MAX_TEXTURE)) {
			ValidationProblems.report("Beam style " + id + ": texture must be at most " + MAX_TEXTURE + "x" + MAX_TEXTURE);
		}
		if ((color >>> 24) == 0 && (endColor >>> 24) == 0) {
			ValidationProblems.report("Beam style " + id + ": color and endColor are both fully transparent (ARGB alpha is the top byte)");
		}
	}

	/** A straight band from one endpoint to the other; glows, lasts one second. */
	public static DynamicBeamStyle beam(String id, int argb, float width) {
		return new DynamicBeamStyle(id, DynamicBeamKind.BEAM, argb, argb, width, width, null, true, 0, 0, 0, 8, 0, 20, 3,
				10, DynamicTrailTrigger.NONE);
	}

	/** Forking electricity between the endpoints; glows, re-forks 12 times a second, lasts half a second. */
	public static DynamicBeamStyle arc(String id, int argb, float width) {
		return new DynamicBeamStyle(id, DynamicBeamKind.ARC, argb, argb, width, width, null, true, 0.35F, 12, 0, 12, 0,
				10, 2, 10, DynamicTrailTrigger.NONE);
	}

	/** A sagging line between the endpoints, lit like the world; lasts until stopped. */
	public static DynamicBeamStyle rope(String id, int argb, float width) {
		return new DynamicBeamStyle(id, DynamicBeamKind.ROPE, argb, argb, width, width, null, false, 0.05F, 0.5F, 0, 16,
				0.6F, 0, 0, 10, DynamicTrailTrigger.NONE);
	}

	/** A ribbon behind its anchor that fades to clear over {@code trailTicks}; glows. */
	public static DynamicBeamStyle trail(String id, int argb, float width, DynamicTrailTrigger trigger) {
		return new DynamicBeamStyle(id, DynamicBeamKind.TRAIL, argb, argb & 0x00FFFFFF, width, width * 0.25F, null, true,
				0, 0, 0, 1, 0, 40, 0, 10, trigger);
	}

	public DynamicBeamStyle withColors(int start, int end) {
		return new DynamicBeamStyle(id, kind, start, end, width, endWidth, texture, glow, wobble, wobbleSpeed, scroll,
				segments, sag, durationTicks, fadeTicks, trailTicks, trigger);
	}

	public DynamicBeamStyle withWidths(float start, float end) {
		return new DynamicBeamStyle(id, kind, color, endColor, start, end, texture, glow, wobble, wobbleSpeed, scroll,
				segments, sag, durationTicks, fadeTicks, trailTicks, trigger);
	}

	public DynamicBeamStyle withTexture(@Nullable DynamicTextureSpec value) {
		return new DynamicBeamStyle(id, kind, color, endColor, width, endWidth, value, glow, wobble, wobbleSpeed, scroll,
				segments, sag, durationTicks, fadeTicks, trailTicks, trigger);
	}

	public DynamicBeamStyle withGlow(boolean value) {
		return new DynamicBeamStyle(id, kind, color, endColor, width, endWidth, texture, value, wobble, wobbleSpeed, scroll,
				segments, sag, durationTicks, fadeTicks, trailTicks, trigger);
	}

	public DynamicBeamStyle withWobble(float amplitude, float speed) {
		return new DynamicBeamStyle(id, kind, color, endColor, width, endWidth, texture, glow, amplitude, speed, scroll,
				segments, sag, durationTicks, fadeTicks, trailTicks, trigger);
	}

	public DynamicBeamStyle withScroll(float blocksPerSecond) {
		return new DynamicBeamStyle(id, kind, color, endColor, width, endWidth, texture, glow, wobble, wobbleSpeed,
				blocksPerSecond, segments, sag, durationTicks, fadeTicks, trailTicks, trigger);
	}

	public DynamicBeamStyle withSegments(int value) {
		return new DynamicBeamStyle(id, kind, color, endColor, width, endWidth, texture, glow, wobble, wobbleSpeed, scroll,
				value, sag, durationTicks, fadeTicks, trailTicks, trigger);
	}

	public DynamicBeamStyle withSag(float blocks) {
		return new DynamicBeamStyle(id, kind, color, endColor, width, endWidth, texture, glow, wobble, wobbleSpeed, scroll,
				segments, blocks, durationTicks, fadeTicks, trailTicks, trigger);
	}

	public DynamicBeamStyle withDuration(int ticks) {
		return new DynamicBeamStyle(id, kind, color, endColor, width, endWidth, texture, glow, wobble, wobbleSpeed, scroll,
				segments, sag, ticks, fadeTicks, trailTicks, trigger);
	}

	public DynamicBeamStyle withFade(int ticks) {
		return new DynamicBeamStyle(id, kind, color, endColor, width, endWidth, texture, glow, wobble, wobbleSpeed, scroll,
				segments, sag, durationTicks, ticks, trailTicks, trigger);
	}

	public DynamicBeamStyle withTrailTicks(int ticks) {
		return new DynamicBeamStyle(id, kind, color, endColor, width, endWidth, texture, glow, wobble, wobbleSpeed, scroll,
				segments, sag, durationTicks, fadeTicks, ticks, trigger);
	}

	public DynamicBeamStyle withTrigger(DynamicTrailTrigger value) {
		return new DynamicBeamStyle(id, kind, color, endColor, width, endWidth, texture, glow, wobble, wobbleSpeed, scroll,
				segments, sag, durationTicks, fadeTicks, trailTicks, value);
	}

	private static void check(String id, String name, float value, float min, float max) {
		if (!(value >= min && value <= max)) {
			ValidationProblems.report("Beam style " + id + ": " + name + " must be " + min + "-" + max + ", not " + value);
		}
	}
}
