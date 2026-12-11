package com.yeyito.littlechemistry.content;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DynamicRarityPaletteTest {
	@AfterEach
	void reset() {
		DynamicRarity.usePalette((int[]) null);
	}

	@Test
	void defaultsToChatColours() {
		assertEquals(0xFFAA00, DynamicRarity.LEGENDARY.rgb());
		assertEquals(0xFFFFFF, DynamicRarity.COMMON.rgb());
		assertEquals("Mythical", DynamicRarity.MYTHICAL.label());
	}

	@Test
	void hostPaletteRecoloursEveryTier() {
		int[] palette = {0xFFFFFF, 0x5ED84E, 0x459CFF, 0xB25BFF, 0xFF9B1C, 0xFF366A};
		DynamicRarity.usePalette(palette);
		palette[1] = 0; // the runtime keeps its own copy
		assertEquals(0x5ED84E, DynamicRarity.UNCOMMON.rgb());
		assertEquals(0xFF366A, DynamicRarity.MYTHICAL.rgb());
		assertEquals(0xFF9B1C, DynamicRarity.LEGENDARY.nameStyle().getColor().getValue());
	}

	@Test
	void paletteNeedsSixColours() {
		assertThrows(IllegalArgumentException.class, () -> DynamicRarity.usePalette(1, 2, 3));
	}
}
