package com.yeyito.littlechemistry;

import com.yeyito.littlechemistry.content.DynamicRarity;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LootTintPaletteTest {
	@Test
	void modifierShiftMovesTheTierWithinTheSixTiers() {
		assertEquals(DynamicRarity.RARE, LootTintPalette.shifted(DynamicRarity.RARE, 0));
		assertEquals(DynamicRarity.EPIC, LootTintPalette.shifted(DynamicRarity.UNCOMMON, 2));
		assertEquals(DynamicRarity.COMMON, LootTintPalette.shifted(DynamicRarity.UNCOMMON, -3));
		assertEquals(DynamicRarity.values()[DynamicRarity.values().length - 1],
				LootTintPalette.shifted(DynamicRarity.LEGENDARY, 5));
	}
}
