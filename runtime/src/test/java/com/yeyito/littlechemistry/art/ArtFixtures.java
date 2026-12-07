package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;

/** Deterministic textures for the art tests. */
final class ArtFixtures {
	private ArtFixtures() {
	}

	/** An opaque landscape: sky gradient, hills, a sun; detail at every pixel so it is no upscale. */
	static DynamicTextureSpec landscape(int width, int height) {
		int[] argb = new int[width * height];
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				int rgb;
				double hill = height * (0.55 + 0.12 * Math.sin(x * 6.0 / width));
				if (Math.hypot(x - width * 0.7, y - height * 0.25) < height * 0.12) rgb = 0xFFE080;
				else if (y > hill) rgb = (y * 7 + x * 3) % 3 == 0 ? 0x2E6B2A : (x + y) % 2 == 0 ? 0x3C8A35 : 0x24561F;
				else {
					int shade = 0x40 + y * 0x60 / height;
					rgb = shade << 16 | (shade + 0x20) << 8 | 0xD0 - ((x + y) % 2) * 8;
				}
				argb[y * width + x] = 0xFF000000 | rgb;
			}
		}
		return DynamicTextureSpec.fromArgb(width, height, argb);
	}

	/** A white diamond-shaped dye mask with a grey shaded half. */
	static DynamicTextureSpec mask(int width, int height) {
		int[] argb = new int[width * height];
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				double dx = Math.abs(x + 0.5 - width / 2.0) / (width / 2.0);
				double dy = Math.abs(y + 0.5 - height / 2.0) / (height / 2.0);
				if (dx + dy < 0.7) argb[y * width + x] = x < width / 2 ? 0xFFFFFFFF : 0xFFB0B0B0;
			}
		}
		if (width >= 40) argb[3 * width + 3] = 0xFFFFFFFF; // one detail pixel: not a plain 2x upscale
		return DynamicTextureSpec.fromArgb(width, height, argb);
	}

	static DynamicTextureSpec filled(int width, int height, int argb) {
		int[] pixels = new int[width * height];
		java.util.Arrays.fill(pixels, argb);
		return DynamicTextureSpec.fromArgb(width, height, pixels);
	}

	/** {@code texture} with each pixel doubled. */
	static DynamicTextureSpec doubled(DynamicTextureSpec texture) {
		int width = texture.width();
		int[] source = texture.argb();
		int[] argb = new int[width * 2 * texture.height() * 2];
		for (int y = 0; y < texture.height() * 2; y++) {
			for (int x = 0; x < width * 2; x++) argb[y * width * 2 + x] = source[(y / 2) * width + x / 2];
		}
		return DynamicTextureSpec.fromArgb(width * 2, texture.height() * 2, argb);
	}
}
