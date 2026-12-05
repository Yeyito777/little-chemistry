package com.yeyito.littlechemistry.progression;

/** The invented-profession robe painted onto the villager model's 64x64 texture layout. */
public final class ProgressionRobe {
	private ProgressionRobe() {
	}

	/** ARGB pixels of the robe overlay on the 64x64 villager layout (client texture and preview). */
	public static int[] paint(int robe, int trim) {
		int[] pixels = new int[64 * 64];
		int base = 0xFF000000 | robe;
		int dark = 0xFF000000 | shade(robe, 0.78F);
		int edge = 0xFF000000 | trim;
		// Jacket: box (8x20x6) at UV 0,38: top/bottom at y 38-43, sides y 44-63.
		for (int y = 38; y < 64; y++) for (int x = 0; x < 28; x++) {
			if (y < 44 && (x < 6 || x >= 22)) continue;
			boolean hem = y >= 61;
			boolean belt = y == 51 || y == 52;
			boolean seam = y >= 44 && (x == 9 || x == 10);
			boolean fold = ((x + y) & 3) == 0 && y >= 44;
			pixels[y * 64 + x] = hem || belt || seam ? edge : fold ? dark : base;
		}
		// Arms: sleeves at UV 44,22 (4x8x4) and folded forearms at UV 40,38 (8x4x4).
		for (int y = 22; y < 34; y++) for (int x = 44; x < 60; x++) {
			if (y < 26 && (x < 48 || x >= 56)) continue;
			pixels[y * 64 + x] = y >= 32 ? edge : base;
		}
		for (int y = 38; y < 46; y++) for (int x = 40; x < 64; x++) {
			if (y < 42 && (x < 44 || x >= 60)) continue;
			pixels[y * 64 + x] = (x & 3) == 0 ? dark : base;
		}
		return pixels;
	}

	static int shade(int rgb, float factor) {
		int r = (int) ((rgb >> 16 & 0xFF) * factor);
		int g = (int) ((rgb >> 8 & 0xFF) * factor);
		int b = (int) ((rgb & 0xFF) * factor);
		return r << 16 | g << 8 | b;
	}

}
