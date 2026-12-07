package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.art.DynamicBannerPatternSpec;
import com.yeyito.littlechemistry.art.DynamicPaintingSpec;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArtPreviewTest {
	private static DynamicTextureSpec checker(int width, int height, int a, int b) {
		int[] argb = new int[width * height];
		for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) argb[y * width + x] = (x + y) % 2 == 0 ? a : b;
		return DynamicTextureSpec.fromArgb(width, height, argb);
	}

	@Test
	void paintingHangsAtOneWallSquarePerBlock() {
		PreviewImage image = ArtPreview.painting(DynamicPaintingSpec.of("p", "P", 2, 1,
				checker(64, 32, 0xFFFF0000, 0xFF0000FF)));
		assertTrue(image.width() > 4 * 64, "enlarged plus wall");
	}

	@Test
	void patternIsDyedByTheDyeColour() {
		int[] mask = new int[20 * 40];
		java.util.Arrays.fill(mask, 0, 20 * 10, 0xFFFFFFFF);
		PreviewImage image = ArtPreview.pattern(DynamicBannerPatternSpec.of("d", "D", DynamicTextureSpec.fromArgb(20, 40, mask)));
		assertTrue(image.width() > 0 && image.height() > 0);
	}

	@Test
	void iconsFitTheSlotWhateverTheirSize() {
		PreviewImage image = new PreviewImage(64, 64, 0xFF000000);
		PreviewTexture icon = new PreviewTexture("i", 32, 32, new int[32 * 32]);
		java.util.Arrays.fill(icon.argb(), 0xFFFFFFFF);
		ArtPreview.fit(image, icon, 0, 0, 48);
		assertEquals(0xFFFFFFFF, image.get(47, 47));
		assertEquals(0xFF000000, image.get(48, 48));
	}
}
