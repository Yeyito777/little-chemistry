package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicEnchantmentSpec;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EnchantmentPreviewTest {
	private static DynamicEnchantmentSpec sharpnessLike() {
		return DynamicEnchantmentSpec.of("Keen", 5, List.of("#minecraft:enchantable/sword"), List.of("mainhand"))
				.withCosts(1, 11, 21, 11).withWeight(10);
	}

	@Test
	void levelThirtyBooksRollThreeOrFourLikeSharpness() {
		// Book: power 31 +-15% = 26..36; III covers 23..43 and IV starts at 34.
		assertEquals(new TreeSet<>(List.of(3, 4)), EnchantmentPreview.rollable(sharpnessLike(), 30, 1));
		assertEquals(new TreeSet<>(List.of(1)), EnchantmentPreview.rollable(sharpnessLike(), 1, 1));
	}

	@Test
	void treasureIsNeverOfferedByTheTable() {
		List<String> lines = EnchantmentPreview.rollTable(sharpnessLike().asTreasure());
		assertEquals(1, lines.size());
		assertTrue(lines.getFirst().contains("never"));
	}

	@Test
	void namesFollowVanillaLevelRules() {
		assertEquals("MENDING", EnchantmentPreview.fullName("MENDING", 1, 1));
		assertEquals("KEEN I", EnchantmentPreview.fullName("KEEN", 1, 5));
		assertEquals("KEEN IV", EnchantmentPreview.fullName("KEEN", 4, 5));
	}
}
