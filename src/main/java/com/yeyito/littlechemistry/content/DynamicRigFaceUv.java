package com.yeyito.littlechemistry.content;

/**
 * Explicit skin-pixel rectangle for one cube face, replacing its box-UV rectangle. {@code (u0,v0)} is the face image's
 * top-left as it appears in the vanilla cuboid net and {@code (u1,v1)} its bottom-right; swap a pair to flip.
 */
public record DynamicRigFaceUv(float u0, float v0, float u1, float v1) {
	public DynamicRigFaceUv {
		if (!Float.isFinite(u0) || !Float.isFinite(v0) || !Float.isFinite(u1) || !Float.isFinite(v1)
				|| u0 < 0 || v0 < 0 || u1 < 0 || v1 < 0) {
			throw new IllegalArgumentException("Face UV coordinates must be finite skin pixels >= 0");
		}
	}

	void requireWithin(int width, int height, String where) {
		if (Math.max(u0, u1) > width || Math.max(v0, v1) > height) {
			throw new IllegalArgumentException(where + " face UV [" + u0 + "," + v0 + "," + u1 + "," + v1
					+ "] lies outside the " + width + "x" + height + " skin");
		}
	}
}
