package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicAlchemy;
import com.yeyito.littlechemistry.content.DynamicAlchemyTest;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import com.yeyito.littlechemistry.content.DynamicPotionEffect;
import com.yeyito.littlechemistry.content.DynamicPotionSpec;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EffectPreviewTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void potionColourIsTheOverrideOrTheLevelWeightedBlend() {
		DynamicEffectSpec red = DynamicEffectSpec.harmful("red_pain", "Red Pain", 0xFF0000, DynamicAlchemyTest.icon(18));
		DynamicEffectSpec blue = DynamicEffectSpec.beneficial("blue_calm", "Blue Calm", 0x0000FF, DynamicAlchemyTest.icon(18));
		DynamicPotionSpec mixed = DynamicPotionSpec.of("mixed", "Mixed",
				new DynamicPotionEffect("red_pain", 100, 2), new DynamicPotionEffect("blue_calm", 100, 0));
		DynamicAlchemy alchemy = new DynamicAlchemy(List.of(red, blue), List.of(mixed));
		assertEquals(0xBF003F, EffectPreview.liquidColor(mixed, alchemy));
		assertEquals(0x123456, EffectPreview.liquidColor(mixed.withColor(0x123456), alchemy));
	}

	@Test
	void sheetHasACellPerEffectAndPotion() {
		DynamicAlchemy alchemy = new DynamicAlchemy(List.of(DynamicAlchemyTest.quicksilver()),
				List.of(DynamicAlchemyTest.haste()));
		PreviewImage sheet = EffectPreview.sheet(alchemy);
		assertTrue(sheet.width() >= 900 && sheet.height() >= 500, sheet.width() + "x" + sheet.height());
	}
}
