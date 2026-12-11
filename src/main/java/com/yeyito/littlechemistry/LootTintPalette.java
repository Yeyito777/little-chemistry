package com.yeyito.littlechemistry;

import com.yeyito.littlechemistry.content.DynamicRarity;

/**
 * Little Chemistry's rarity colours ("Loot Tint", from the Backrooms mod's approved design): common, uncommon, rare,
 * epic, legendary, mythical. Installed on both sides so names in chat, tooltips, and menus share them.
 */
public final class LootTintPalette {
	public static final int[] RGB = {0xFFFFFF, 0x5ED84E, 0x459CFF, 0xB25BFF, 0xFF9B1C, 0xFF366A};

	private LootTintPalette() {
	}

	public static void install() {
		DynamicRarity.usePalette(RGB);
	}
}
