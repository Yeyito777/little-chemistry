package com.yeyito.littlechemistry.ability.layout;

/**
 * Where the player put one HUD element, stored relative to the nearest screen anchor so it keeps its place when the
 * window or GUI scale changes. {@code h}/{@code v} pick the anchor (-1 left/top edge, 0 centre line, 1 right/bottom
 * edge) and {@code dx}/{@code dy} the offset from it: of the element's left/top edge, centre, or right/bottom edge
 * respectively. {@code scale} multiplies the element's own size. An element the player only hid has no position
 * ({@code moved} false) and keeps its default spot.
 */
public record HudPlacement(boolean moved, int h, int v, int dx, int dy, float scale, boolean hidden) {
	public static final float MIN_SCALE = 0.5F;
	public static final float MAX_SCALE = 4.0F;
	/** Hidden, never moved. */
	public static final HudPlacement HIDDEN = new HudPlacement(false, -1, -1, 0, 0, 1.0F, true);

	public HudPlacement {
		h = Integer.signum(h);
		v = Integer.signum(v);
		scale = clampScale(scale);
	}

	public static float clampScale(float scale) {
		if (!(scale > 0) || Float.isInfinite(scale)) return 1.0F;
		return Math.max(MIN_SCALE, Math.min(MAX_SCALE, scale));
	}

	/**
	 * The placement of a box the player dropped at {@code rect} (already scaled): anchored to the nearest third of the
	 * screen on each axis.
	 */
	public static HudPlacement of(HudRect rect, int width, int height, float scale, boolean hidden) {
		return of(rect, width, height, scale, hidden, horizontal(rect, width), vertical(rect, height));
	}

	/** The placement of a box dropped at {@code rect}, anchored as given (e.g. like the element it was lined up with). */
	public static HudPlacement of(HudRect rect, int width, int height, float scale, boolean hidden, int h, int v) {
		h = Integer.signum(h);
		v = Integer.signum(v);
		return new HudPlacement(true, h, v, offset(h, rect.x(), rect.w(), width), offset(v, rect.y(), rect.h(), height),
				scale, hidden);
	}

	/** The nearest horizontal anchor of a box: -1 left third, 0 middle, 1 right third. */
	public static int horizontal(HudRect rect, int width) {
		return third(rect.x() + rect.w() / 2.0, width);
	}

	public static int vertical(HudRect rect, int height) {
		return third(rect.y() + rect.h() / 2.0, height);
	}

	private static int third(double center, int size) {
		if (center < size / 3.0) return -1;
		if (center > size * 2 / 3.0) return 1;
		return 0;
	}

	private static int offset(int anchor, int start, int length, int size) {
		return switch (anchor) {
			case -1 -> start;
			case 1 -> start + length - size;
			default -> (int) Math.round(start + length / 2.0 - size / 2.0);
		};
	}

	private static int start(int anchor, int offset, int length, int size) {
		return switch (anchor) {
			case -1 -> offset;
			case 1 -> size + offset - length;
			default -> (int) Math.round(size / 2.0 + offset - length / 2.0);
		};
	}

	public static int scaled(int natural, float scale) {
		return Math.max(1, Math.round(natural * scale));
	}

	/**
	 * The on-screen box for an element of natural size {@code w x h} on a {@code width x height} GUI: anchored, scaled,
	 * and pushed back fully on screen (top-left wins when the element is bigger than the screen).
	 */
	public HudRect resolve(int w, int h, int width, int height) {
		int sw = scaled(w, scale);
		int sh = scaled(h, scale);
		int x = clamp(start(this.h, dx, sw, width), sw, width);
		int y = clamp(start(v, dy, sh, height), sh, height);
		return new HudRect(x, y, sw, sh);
	}

	static int clamp(int start, int length, int size) {
		return Math.max(0, Math.min(start, size - length));
	}

	public HudPlacement withHidden(boolean value) {
		return new HudPlacement(moved, h, v, dx, dy, scale, value);
	}

	/** Nothing differs from the default (shown, not moved). */
	public boolean isDefault() {
		return !moved && !hidden;
	}
}
