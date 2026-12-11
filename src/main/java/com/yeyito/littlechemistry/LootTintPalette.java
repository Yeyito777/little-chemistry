package com.yeyito.littlechemistry;

import com.yeyito.littlechemistry.content.DynamicRarity;

/**
 * Little Chemistry's rarity colours ("Loot Tint", from the Backrooms mod's approved design): common, uncommon, rare,
 * epic, legendary, mythical. Installed on both sides so names in chat, tooltips, and menus share them.
 */
public final class LootTintPalette {
	public static final int[] RGB = {0xFFFFFF, 0x5ED84E, 0x459CFF, 0xB25BFF, 0xFF9B1C, 0xFF366A};

	private static boolean modifiersHooked;

	private LootTintPalette() {
	}

	public static synchronized void install() {
		DynamicRarity.usePalette(RGB);
		if (modifiersHooked) return;
		modifiersHooked = true;
		// Modifiers carried by a stack shift its tier (clamped to common..mythical), so the Loot Tint shows it.
		DynamicRarity.addStackModifier((stack, base) -> shifted(base,
				com.yeyito.littlechemistry.modifier.Modifiers.rarityShift(stack)));
	}

	static DynamicRarity shifted(DynamicRarity base, int shift) {
		if (shift == 0) return base;
		DynamicRarity[] tiers = DynamicRarity.values();
		return tiers[Math.max(0, Math.min(tiers.length - 1, base.ordinal() + shift))];
	}
}
