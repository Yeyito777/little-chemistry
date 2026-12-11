package com.yeyito.littlechemistry.modifier;

import java.util.Locale;

/**
 * What a modifier does for whatever carries it: a {@link #BUFF} helps its bearer (a Sharp sword, a Vampiric zombie), a
 * {@link #CURSE} hurts it (a Fragile sword, a Glassy mob), a {@link #QUIRK} is neither or both (Pink, Floaty). A host
 * decides how to present it: a buffed hostile mob is bad news for the player who meets it.
 */
public enum ModifierPolarity {
	BUFF, QUIRK, CURSE;

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static ModifierPolarity parse(String value) {
		if (value != null) {
			for (ModifierPolarity polarity : values()) if (polarity.serializedName().equals(value.strip())) return polarity;
		}
		throw new IllegalArgumentException("Unknown polarity '" + value + "': use buff, quirk, or curse");
	}
}
