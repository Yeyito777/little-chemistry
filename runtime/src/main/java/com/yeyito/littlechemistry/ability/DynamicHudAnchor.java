package com.yeyito.littlechemistry.ability;

import java.util.Locale;

/**
 * Where a HUD piece sits. Pieces sharing an anchor stack without overlapping, in declaration order: top and middle
 * anchors grow downward, bottom and hotbar anchors grow upward. {@code HOTBAR} is centred above the health and food
 * rows, {@code HOTBAR_LEFT} beside the off-hand slot, {@code HOTBAR_RIGHT} above the ability bar right of the hotbar.
 */
public enum DynamicHudAnchor {
	TOP_LEFT, TOP, TOP_RIGHT, LEFT, RIGHT, CROSSHAIR, BOTTOM_LEFT, BOTTOM_RIGHT, HOTBAR, HOTBAR_LEFT, HOTBAR_RIGHT;

	public boolean growsUp() {
		return switch (this) {
			case BOTTOM_LEFT, BOTTOM_RIGHT, HOTBAR, HOTBAR_LEFT, HOTBAR_RIGHT -> true;
			default -> false;
		};
	}

	/** -1 left-aligned, 0 centred, 1 right-aligned. */
	public int alignment() {
		return switch (this) {
			case TOP_LEFT, LEFT, BOTTOM_LEFT, HOTBAR_RIGHT -> -1;
			case TOP, CROSSHAIR, HOTBAR -> 0;
			case TOP_RIGHT, RIGHT, BOTTOM_RIGHT, HOTBAR_LEFT -> 1;
		};
	}

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static DynamicHudAnchor parse(String value) {
		return valueOf(value.toUpperCase(Locale.ROOT));
	}
}
