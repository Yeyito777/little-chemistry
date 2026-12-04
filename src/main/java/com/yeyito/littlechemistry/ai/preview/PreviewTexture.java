package com.yeyito.littlechemistry.ai.preview;

/** A preview texture: row-major ARGB pixels. */
public record PreviewTexture(String id, int width, int height, int[] argb) {
	public PreviewTexture {
		if (id == null || id.isBlank()) throw new IllegalArgumentException("Preview texture ID is required");
		if (width < 1 || height < 1 || argb == null || argb.length != width * height) {
			throw new IllegalArgumentException("Preview texture '" + id + "' needs width*height ARGB pixels");
		}
	}

	int sample(float u, float v) {
		int x = Math.min(width - 1, Math.max(0, (int) Math.floor(u)));
		int y = Math.min(height - 1, Math.max(0, (int) Math.floor(v)));
		return argb[y * width + x];
	}
}
