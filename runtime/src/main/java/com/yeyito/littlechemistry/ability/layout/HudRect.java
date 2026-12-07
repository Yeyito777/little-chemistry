package com.yeyito.littlechemistry.ability.layout;

/** A box on the HUD in GUI pixels, top-left at (x, y). */
public record HudRect(int x, int y, int w, int h) {
	public int right() {
		return x + w;
	}

	public int bottom() {
		return y + h;
	}

	public int centerX() {
		return x + w / 2;
	}

	public int centerY() {
		return y + h / 2;
	}

	public boolean contains(double px, double py) {
		return px >= x && px < x + w && py >= y && py < y + h;
	}

	/** Whether the boxes come closer than {@code gap} pixels on both axes. */
	public boolean overlaps(HudRect other, int gap) {
		return x < other.right() + gap && other.x < right() + gap && y < other.bottom() + gap && other.y < bottom() + gap;
	}

	public HudRect at(int left, int top) {
		return new HudRect(left, top, w, h);
	}
}
