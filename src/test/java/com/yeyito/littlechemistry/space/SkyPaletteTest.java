package com.yeyito.littlechemistry.space;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SkyPaletteTest {
	@Test
	void groundLevelKeepsVanillaColours() {
		assertArrayEquals(new float[] {0.47F, 0.65F, 1.0F}, SkyPalette.sky(0.47F, 0.65F, 1.0F, 0.0));
		assertArrayEquals(new float[] {0.7F, 0.8F, 1.0F}, SkyPalette.fog(0.7F, 0.8F, 1.0F, 0.0));
		assertEquals(0.0, SkyPalette.strength(SpaceAltitude.ATMOSPHERE_START_Y));
		assertEquals(0.0, SkyPalette.clarity(200));
		assertEquals(0.4F, SkyPalette.starBrightness(0.4F, 0.0));
		assertEquals(1.0F, SkyPalette.sunScale(0.0));
	}

	@Test
	void daytimeSkyDarkensToBlackInSpace() {
		double previous = Double.MAX_VALUE;
		for (double t = 0.0; t <= 1.0; t += 0.05) {
			float[] sky = SkyPalette.sky(0.47F, 0.65F, 1.0F, t);
			double brightness = sky[0] + sky[1] + sky[2];
			assertTrue(brightness <= previous + 1e-6, "sky brightened at t=" + t);
			previous = brightness;
		}
		float[] space = SkyPalette.sky(0.47F, 0.65F, 1.0F, 1.0);
		assertTrue(space[0] + space[1] + space[2] < 0.01);
	}

	@Test
	void nightStaysDark() {
		float[] night = SkyPalette.sky(0.0F, 0.0F, 0.02F, 0.5);
		assertTrue(night[0] + night[1] + night[2] < 0.05);
	}

	@Test
	void starsShineInDaylightInSpace() {
		assertEquals(1.0F, SkyPalette.starBrightness(0.0F, 1.0));
		assertTrue(SkyPalette.starBrightness(0.0F, 0.3) < 0.01F);
	}

	@Test
	void cloudsAndSunsetFadeWithHeight() {
		assertEquals(1.0F, SkyPalette.cloudAlpha(1.0F, 500));
		assertEquals(0.0F, SkyPalette.cloudAlpha(1.0F, 3_000));
		assertEquals(0.8F, SkyPalette.sunsetAlpha(0.8F, 0.1), 1e-6F);
		assertEquals(0.0F, SkyPalette.sunsetAlpha(0.8F, 0.6));
	}

	@Test
	void groundShowsFaintlyFromJustAboveTheBuildTopAndClearsByThirtyThousand() {
		assertEquals(0.0, SkyPalette.clarity(SpaceAltitude.ATMOSPHERE_START_Y));
		double atFiveHundred = SkyPalette.clarity(500);
		double atOneThousand = SkyPalette.clarity(1_000);
		assertTrue(atFiveHundred > 0.1 && atFiveHundred < 0.3, "clarity at 500 " + atFiveHundred);
		assertTrue(atOneThousand > 0.3 && atOneThousand < 0.5, "clarity at 1k " + atOneThousand);
		double previous = 0;
		for (double y = 320; y <= 70_000; y *= 1.1) {
			double clarity = SkyPalette.clarity(y);
			assertTrue(clarity >= previous);
			previous = clarity;
		}
		assertEquals(1.0, SkyPalette.clarity(30_000), 1e-9);
		assertEquals(1.0, SkyPalette.strength(SpaceAltitude.ATMOSPHERE_START_Y + 60));
	}
}
