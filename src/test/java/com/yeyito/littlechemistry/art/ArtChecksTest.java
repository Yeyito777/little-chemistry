package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArtChecksTest {
	@Test
	void sixteenPixelIconsKeepTheirRules() {
		assertNull(ArtChecks.iconProblem(ArtFixtures.filled(16, 16, 0xFF808080)));
	}

	@Test
	void upscaledHighResolutionIconsAreRejected() {
		DynamicTextureSpec small = ArtFixtures.landscape(16, 16);
		String problem = ArtChecks.iconProblem(ArtFixtures.doubled(small));
		assertNotNull(problem);
		assertTrue(problem.contains("2x upscale"), problem);
		String fourfold = ArtChecks.iconProblem(ArtFixtures.doubled(ArtFixtures.doubled(small)));
		assertTrue(fourfold.contains("4x upscale of a 16x16"), fourfold);
		assertNull(ArtChecks.iconProblem(ArtFixtures.landscape(32, 32)));
	}

	@Test
	void nearlyEmptyHighResolutionIconsAreRejected() {
		int[] argb = new int[32 * 32];
		argb[0] = 0xFFFFFFFF;
		argb[33] = 0xFF000000;
		assertTrue(ArtChecks.iconProblem(DynamicTextureSpec.fromArgb(32, 32, argb)).contains("visible pixels"));
	}

	@Test
	void paintingsNeedPaletteContrastAndCoverage() {
		assertEquals(List.of(), ArtChecks.paintingProblems(
				DynamicPaintingSpec.of("vale", "Vale", 2, 2, ArtFixtures.landscape(64, 64))));
		List<String> flat = ArtChecks.paintingProblems(
				DynamicPaintingSpec.of("flat", "Flat", 1, 1, ArtFixtures.filled(16, 16, 0xFF336699)));
		assertTrue(flat.stream().anyMatch(problem -> problem.contains("colours")), flat.toString());
		assertTrue(flat.stream().anyMatch(problem -> problem.contains("contrast")), flat.toString());
		assertTrue(flat.stream().anyMatch(problem -> problem.contains("one flat colour")), flat.toString());
		List<String> upscaled = ArtChecks.paintingProblems(
				DynamicPaintingSpec.of("up", "Up", 2, 2, ArtFixtures.doubled(ArtFixtures.landscape(32, 32))));
		assertTrue(upscaled.stream().anyMatch(problem -> problem.contains("upscale")), upscaled.toString());
	}

	@Test
	void bannerMasksAreWhiteSolidAndPartial() {
		assertEquals(List.of(), ArtChecks.patternProblems(
				DynamicBannerPatternSpec.of("ok", "Ok", ArtFixtures.mask(20, 40))));
		List<String> coloured = ArtChecks.patternProblems(
				DynamicBannerPatternSpec.of("red", "Red", recolour(ArtFixtures.mask(20, 40), 0xFFFF2020)));
		assertTrue(coloured.getFirst().contains("dye mask"), coloured.toString());
		List<String> full = ArtChecks.patternProblems(
				DynamicBannerPatternSpec.of("full", "Full", ArtFixtures.filled(20, 40, 0xFFFFFFFF)));
		assertTrue(full.stream().anyMatch(problem -> problem.contains("whole face")), full.toString());
		int[] speckles = new int[20 * 40];
		for (int index = 0; index < speckles.length; index += 3) if ((index / 20) % 2 == 0) speckles[index] = 0xFFFFFFFF;
		List<String> speckled = ArtChecks.patternProblems(
				DynamicBannerPatternSpec.of("dots", "Dots", DynamicTextureSpec.fromArgb(20, 40, speckles)));
		assertTrue(speckled.stream().anyMatch(problem -> problem.contains("speckled")), speckled.toString());
	}

	private static DynamicTextureSpec recolour(DynamicTextureSpec texture, int argb) {
		int[] pixels = texture.argb();
		for (int index = 0; index < pixels.length; index++) if (pixels[index] >>> 24 != 0) pixels[index] = argb;
		return DynamicTextureSpec.fromArgb(texture.width(), texture.height(), pixels);
	}
}
