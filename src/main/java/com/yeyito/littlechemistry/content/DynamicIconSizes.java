package com.yeyito.littlechemistry.content;

/**
 * Flat item icons (inventory, hand, item frames, tooltips, the recipe viewer) may be 16x16, 32x32, or 64x64. Every
 * size spans the same icon box: a 32x32 icon draws its pixels at half the size of a 16x16 one, so the item keeps
 * vanilla's silhouette scale and only gains detail. One content may mix sizes across its icon states, and a world
 * mixes them freely; each icon is its own runtime texture, so there is no shared atlas to resize.
 */
public final class DynamicIconSizes {
	public static final int[] SIZES = {16, 32, 64};
	public static final int MAX = 64;

	private DynamicIconSizes() {
	}

	public static boolean isIconSize(int width, int height) {
		return width == height && (width == 16 || width == 32 || width == 64);
	}

	/** Rejects anything but a square 16, 32, or 64 pixel icon. */
	public static void require(DynamicTextureSpec texture) {
		if (!isIconSize(texture.width(), texture.height())) {
			throw new IllegalArgumentException("Icons must be 16x16, 32x32, or 64x64 pixels, not "
					+ texture.width() + "x" + texture.height());
		}
	}

	/** The side of a square per-pixel opacity mask, or 0 when it is no icon size. */
	public static int sideOf(boolean[] opaquePixels) {
		if (opaquePixels == null) return 0;
		return switch (opaquePixels.length) {
			case 256 -> 16;
			case 1024 -> 32;
			case 4096 -> 64;
			default -> 0;
		};
	}
}
