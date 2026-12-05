package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.List;

/**
 * Animates one of the content's textures (icon, block face, entity skin, armor sheet, held-model skin, or a glow layer)
 * like a vanilla {@code .mcmeta} strip: the game swaps in each frame for its time, optionally blending into the next
 * one. Frames are the target's size and fully replace its pixels, so the geometry (and any cut-out shape) comes from the
 * target; keep frame 0 the target itself so the inventory and previews read the same. Start from {@link #of} or
 * {@link #strip}.
 *
 * @param target      SHA-256 of the texture to animate (set by the factories)
 * @param frames      2-32 frames, each the target's size
 * @param frameTicks  game ticks each frame shows (1-200) unless {@code frameTimes} says otherwise
 * @param frameTimes  empty, or one tick count per frame (1-200 each), like mcmeta {@code frames[].time}
 * @param interpolate blend each frame into the next over its time (smooth glows, flowing hides)
 */
public record DynamicTextureAnimation(String target, List<DynamicTextureSpec> frames, int frameTicks,
		List<Integer> frameTimes, boolean interpolate) {
	public static final int MAX_FRAMES = 32;

	public DynamicTextureAnimation {
		if (target == null || !target.matches("[a-f0-9]{64}")) throw new IllegalArgumentException("Animation target hash is invalid");
		frames = List.copyOf(frames);
		frameTimes = frameTimes == null ? List.of() : List.copyOf(frameTimes);
		if (frames.size() < 2 || frames.size() > MAX_FRAMES) {
			throw new IllegalArgumentException("A texture animation needs 2-" + MAX_FRAMES + " frames, not " + frames.size());
		}
		int width = frames.getFirst().width();
		int height = frames.getFirst().height();
		for (DynamicTextureSpec frame : frames) {
			if (frame.width() != width || frame.height() != height) {
				throw new IllegalArgumentException("Every animation frame must be " + width + "x" + height);
			}
		}
		if (frameTicks < 1 || frameTicks > 200) throw new IllegalArgumentException("Animation frameTicks must be 1-200");
		if (!frameTimes.isEmpty()) {
			if (frameTimes.size() != frames.size()) {
				throw new IllegalArgumentException("Animation frameTimes needs one entry per frame (" + frames.size() + ")");
			}
			for (int time : frameTimes) {
				if (time < 1 || time > 200) throw new IllegalArgumentException("Each animation frame time must be 1-200 ticks");
			}
		}
	}

	/** Animates {@code base} through {@code frames} (the base's size; frame 0 is normally the base itself). */
	public static DynamicTextureAnimation of(DynamicTextureSpec base, List<DynamicTextureSpec> frames, int frameTicks) {
		requireSize(base.width(), base.height(), frames);
		return new DynamicTextureAnimation(DynamicGlowLayer.hash(base), frames, frameTicks, List.of(), false);
	}

	/** Animates a model texture (block face, entity skin, held-model skin). */
	public static DynamicTextureAnimation of(DynamicBlockTexture base, List<DynamicTextureSpec> frames, int frameTicks) {
		requireSize(base.texture().width(), base.texture().height(), frames);
		return new DynamicTextureAnimation(base.hash(), frames, frameTicks, List.of(), false);
	}

	/** Animates a 64x32 worn armor sheet. */
	public static DynamicTextureAnimation of(DynamicArmorDisplayTextureSpec base, List<DynamicTextureSpec> frames,
			int frameTicks) {
		requireSize(DynamicArmorDisplayTextureSpec.WIDTH, DynamicArmorDisplayTextureSpec.HEIGHT, frames);
		return new DynamicTextureAnimation(DynamicGlowLayer.hash(base), frames, frameTicks, List.of(), false);
	}

	/** Animates a glow layer's own pixels (flickering runes, scrolling lights). */
	public static DynamicTextureAnimation of(DynamicGlowLayer glow, List<DynamicTextureSpec> frames, int frameTicks) {
		return of(glow.texture(), frames, frameTicks);
	}

	/** Like vanilla: {@code strip} stacks frames top to bottom, each the base's size. */
	public static DynamicTextureAnimation strip(DynamicTextureSpec base, DynamicTextureSpec strip, int frameTicks) {
		return of(base, split(strip, base.width(), base.height()), frameTicks);
	}

	public static DynamicTextureAnimation strip(DynamicBlockTexture base, DynamicTextureSpec strip, int frameTicks) {
		return of(base, split(strip, base.texture().width(), base.texture().height()), frameTicks);
	}

	/** Cuts a vertical strip into frames of {@code width}x{@code height}. */
	public static List<DynamicTextureSpec> split(DynamicTextureSpec strip, int width, int height) {
		if (strip.width() != width || strip.height() % height != 0) {
			throw new IllegalArgumentException("An animation strip must be " + width + " wide and a whole number of "
					+ height + "-pixel frames tall, not " + strip.width() + "x" + strip.height());
		}
		int[] pixels = strip.argb();
		List<DynamicTextureSpec> frames = new ArrayList<>();
		for (int top = 0; top < strip.height(); top += height) {
			int[] frame = new int[width * height];
			System.arraycopy(pixels, top * width, frame, 0, frame.length);
			frames.add(DynamicTextureSpec.fromArgb(width, height, frame));
		}
		return frames;
	}

	public DynamicTextureAnimation withInterpolation(boolean value) {
		return new DynamicTextureAnimation(target, frames, frameTicks, frameTimes, value);
	}

	public DynamicTextureAnimation withFrameTimes(List<Integer> ticks) {
		return new DynamicTextureAnimation(target, frames, frameTicks, ticks, interpolate);
	}

	public int width() {
		return frames.getFirst().width();
	}

	public int height() {
		return frames.getFirst().height();
	}

	public int ticks(int frame) {
		return frameTimes.isEmpty() ? frameTicks : frameTimes.get(frame);
	}

	public int cycleTicks() {
		int total = 0;
		for (int frame = 0; frame < frames.size(); frame++) total += ticks(frame);
		return total;
	}

	/**
	 * The frame shown at {@code time} game ticks (fractional between ticks) and, when interpolating, how far (0..1) it
	 * has blended into the next frame: {@code result[0]} frame, {@code result[1]} next frame, {@code result[2]} blend.
	 */
	public double[] sample(double time) {
		int cycle = cycleTicks();
		double position = time % cycle;
		if (position < 0) position += cycle;
		int frame = 0;
		while (frame < frames.size() - 1 && position >= ticks(frame)) {
			position -= ticks(frame);
			frame++;
		}
		double blend = interpolate ? Math.clamp(position / ticks(frame), 0.0, 1.0) : 0.0;
		return new double[] {frame, (frame + 1) % frames.size(), blend};
	}

	private static void requireSize(int width, int height, List<DynamicTextureSpec> frames) {
		for (DynamicTextureSpec frame : frames) {
			if (frame.width() != width || frame.height() != height) {
				throw new IllegalArgumentException("Animation frames must match the animated texture's size " + width
						+ "x" + height + ", not " + frame.width() + "x" + frame.height());
			}
		}
	}
}
