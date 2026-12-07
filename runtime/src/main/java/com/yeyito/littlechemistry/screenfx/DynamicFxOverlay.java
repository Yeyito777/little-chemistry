package com.yeyito.littlechemistry.screenfx;

import com.yeyito.littlechemistry.content.DynamicTextureSpec;

/**
 * A full-screen picture a screen effect draws stretched over the view, like vanilla's carved-pumpkin blur: a helmet
 * visor frame, frost creeping in from the edges, cracked glass, goggles. Transparent pixels show the world; partial
 * alpha blends. Up to 256x256 (it is stretched, so 128x72 or 256x144 keeps a 16:9 screen's proportions).
 */
public record DynamicFxOverlay(String id, DynamicTextureSpec texture) {
	public static final int MIN_SIZE = 16;

	public DynamicFxOverlay {
		if (id == null || !id.matches(DynamicScreenEffect.ID_PATTERN)) {
			throw new IllegalArgumentException("Overlay id must match " + DynamicScreenEffect.ID_PATTERN + ": " + id);
		}
		if (texture == null) throw new IllegalArgumentException("Overlay '" + id + "' needs a texture");
		if (texture.width() < MIN_SIZE || texture.height() < MIN_SIZE) {
			throw new IllegalArgumentException("Overlay '" + id + "' is stretched over the whole screen; draw it at "
					+ "least " + MIN_SIZE + "x" + MIN_SIZE + " (e.g. 128x72)");
		}
	}

	/** The share of pixels that are not fully transparent, 0..1. */
	public float coverage() {
		int[] pixels = texture.argb();
		int covered = 0;
		for (int pixel : pixels) if ((pixel >>> 24) != 0) covered++;
		return covered / (float) pixels.length;
	}
}
