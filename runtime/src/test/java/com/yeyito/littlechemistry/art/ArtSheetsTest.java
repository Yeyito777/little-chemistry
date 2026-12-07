package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArtSheetsTest {
	/** A face whose only pixel is its top-left corner. */
	private static DynamicTextureSpec corner(int width, int height) {
		int[] argb = new int[width * height];
		argb[0] = 0xFFFFFFFF;
		return DynamicTextureSpec.fromArgb(width, height, argb);
	}

	@Test
	void bannerFrontBackAndEdgesFollowTheFlagUvAtDoubleSize() {
		int[] sheet = ArtSheets.bannerSheet(DynamicBannerPatternSpec.of("c", "C", corner(20, 40)));
		int s = ArtSheets.SHEET;
		assertEquals(s * s, sheet.length);
		// Front face starts at (1,1) of the 64 sheet: (2,2)..(3,3) at 2x.
		assertEquals(0xFFFFFFFF, sheet[2 * s + 2]);
		assertEquals(0xFFFFFFFF, sheet[3 * s + 3]);
		assertEquals(0, sheet[2 * s + 4]);
		// Back face (22,1)..(42,1) is mirrored: the corner lands on its right end.
		assertEquals(0xFFFFFFFF, sheet[2 * s + 83]);
		assertEquals(0, sheet[2 * s + 44]);
		// Left edge column and top row repeat the face border.
		assertEquals(0xFFFFFFFF, sheet[2 * s]);
		assertEquals(0xFFFFFFFF, sheet[2]);
	}

	@Test
	void shieldIsDerivedByCoverageWhenNotDrawn() {
		int[] face = new int[20 * 40];
		for (int y = 0; y < 20; y++) for (int x = 0; x < 10; x++) face[y * 20 + x] = 0xFFFFFFFF; // top-left quarter
		DynamicBannerPatternSpec pattern = DynamicBannerPatternSpec.of("q", "Q", DynamicTextureSpec.fromArgb(20, 40, face));
		int[] shield = ArtSheets.shieldFace(pattern);
		assertEquals(24 * 44, shield.length);
		assertEquals(0xFFFFFFFF, shield[0]);
		assertEquals(0, shield[43 * 24 + 23]);
		int covered = 0;
		for (int pixel : shield) if (pixel != 0) covered++;
		assertTrue(Math.abs(covered - 24 * 44 / 4) <= 24, "about a quarter covered: " + covered);
	}

	@Test
	void authoredShieldFaceIsUsedAndDoubled() {
		DynamicBannerPatternSpec pattern = DynamicBannerPatternSpec.of("c", "C", corner(20, 40)).withShield(corner(12, 22));
		int[] sheet = ArtSheets.shieldSheet(pattern);
		int s = ArtSheets.SHEET;
		assertEquals(0xFFFFFFFF, sheet[2 * s + 2]);
		assertEquals(0xFFFFFFFF, sheet[3 * s + 3]);
		assertEquals(0, sheet[2 * s + 4]);
	}
}
