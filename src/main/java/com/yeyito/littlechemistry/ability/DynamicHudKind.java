package com.yeyito.littlechemistry.ability;

import java.util.Locale;

/** The built-in HUD pieces an invention can declare instead of drawing its own. */
public enum DynamicHudKind {
	/** A horizontal or vertical fill bar (optionally segmented, textured, with an icon and a label line). */
	BAR(81, 5),
	/** A 270-degree dial with a needle. */
	GAUGE(32, 32),
	/** A round dial with an arrow, or a heading strip when at least twice as wide as tall, pointing at a target. */
	COMPASS(32, 32),
	/** A round radar of nearby entities that turns with the player. */
	RADAR(48, 48),
	/** A clock that empties while a timer or cooldown runs, with the seconds left. */
	TIMER(16, 16),
	/** A text line with {binding} placeholders. */
	TEXT(0, 9),
	/** An icon with an optional number from its binding. */
	ICON(16, 16);

	private final int defaultWidth;
	private final int defaultHeight;

	DynamicHudKind(int defaultWidth, int defaultHeight) {
		this.defaultWidth = defaultWidth;
		this.defaultHeight = defaultHeight;
	}

	public int defaultWidth() {
		return defaultWidth;
	}

	public int defaultHeight() {
		return defaultHeight;
	}

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static DynamicHudKind parse(String value) {
		return valueOf(value.toUpperCase(Locale.ROOT));
	}
}
