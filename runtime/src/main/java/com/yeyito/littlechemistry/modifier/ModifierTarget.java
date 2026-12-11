package com.yeyito.littlechemistry.modifier;

import java.util.Locale;

/**
 * What a modifier may go on. Entity targets: {@link #MOB} (any living non-player) and {@link #PLAYER}. Item targets
 * by what the stack is (see {@link ItemKinds}): {@link #MELEE}, {@link #RANGED}, {@link #ARMOR}, {@link #TOOL},
 * {@link #CONSUMABLE}, or {@link #ITEM} for any stack.
 */
public enum ModifierTarget {
	MOB, PLAYER, MELEE, RANGED, ARMOR, TOOL, CONSUMABLE, ITEM;

	public boolean item() {
		return this != MOB && this != PLAYER;
	}

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static ModifierTarget parse(String value) {
		if (value != null) {
			for (ModifierTarget target : values()) if (target.serializedName().equals(value.strip())) return target;
		}
		throw new IllegalArgumentException("Unknown modifier target '" + value
				+ "': use mob, player, melee, ranged, armor, tool, consumable, or item");
	}
}
