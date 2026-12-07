package com.yeyito.littlechemistry.content;

/** Optional Minecraft-model UV rectangle, expressed in the conventional 0-16 model texture space. */
public record DynamicBlockUv(float u0, float v0, float u1, float v1) {
	public DynamicBlockUv {
		if (!Float.isFinite(u0) || !Float.isFinite(v0) || !Float.isFinite(u1) || !Float.isFinite(v1)
				|| u0 < 0 || u0 > 16 || v0 < 0 || v0 > 16
				|| u1 < 0 || u1 > 16 || v1 < 0 || v1 > 16 || u0 == u1 || v0 == v1) {
			throw new IllegalArgumentException("Block face UV coordinates must be finite, distinct, and between 0 and 16");
		}
	}

	/**
	 * The default crop of a face from its element coordinates, kept inside the texture. Inside the block's own cell
	 * this is vanilla's crop. A face reaching into a neighbouring cell takes the same crop shifted back into the
	 * texture, and a face longer than 16 pixels along an axis stretches the whole texture along it.
	 */
	public static DynamicBlockUv auto(float u0, float v0, float u1, float v1) {
		float[] u = fit(u0, u1);
		float[] v = fit(v0, v1);
		return new DynamicBlockUv(u[0], v[0], u[1], v[1]);
	}

	private static float[] fit(float a, float b) {
		float low = Math.min(a, b), high = Math.max(a, b);
		if (low >= 0 && high <= 16) return new float[] {a, b};
		float span = high - low;
		float shift;
		if (span >= 16) {
			return a <= b ? new float[] {0, 16} : new float[] {16, 0};
		}
		shift = (float) -Math.floor(low / 16.0) * 16.0F;
		if (high + shift > 16) shift = 16 - high;
		return new float[] {a + shift, b + shift};
	}
}
