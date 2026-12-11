package com.yeyito.littlechemistry.modifier;

import java.util.Locale;

/** Where an item modifier's stack must be for its stats and rules to act on the holder. */
public enum ItemScope {
	/** In the main hand (weapons, tools). */
	MAINHAND,
	/** In either hand (shields, torches, wands). */
	HANDS,
	/** In an armor or body slot. */
	WORN,
	/** Anywhere in the holder's inventory, hands and armor included (charms, Volatile consumables). */
	CARRIED;

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static ItemScope parse(String value) {
		if (value != null) {
			for (ItemScope scope : values()) if (scope.serializedName().equals(value.strip())) return scope;
		}
		throw new IllegalArgumentException("Unknown item scope '" + value + "': use mainhand, hands, worn, or carried");
	}
}
