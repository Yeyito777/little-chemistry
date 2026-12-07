package com.yeyito.littlechemistry.ambience;

/**
 * Java copy of the vanilla lightmap shader ({@code lightmap.fsh}) with an atmosphere look applied the way the client
 * applies it, for previews and tests: the brightness a block lit by {@code block} and {@code sky} light ends up with.
 */
public final class AtmosphereLight {
	/** Vanilla's warm torch tint, BLOCK_LIGHT_TINT default 0xFFD88C. */
	static final float[] BLOCK_TINT = {1F, 0xD8 / 255F, 0x8C / 255F};
	public static final float DEFAULT_GAMMA = 0.5F;

	private AtmosphereLight() {
	}

	/**
	 * RGB 0-1 of light levels {@code block} and {@code sky} (0-15).
	 *
	 * @param skyFactor   daylight 0-1 (1 noon, about 0.2 midnight; 0 with no skylight)
	 * @param ambient     the dimension's ambient light 0-1
	 * @param gamma       the player's Brightness slider 0-1
	 * @param look        the look (VANILLA for none)
	 * @param weight      how far the look has faded in (0-1)
	 */
	public static float[] color(int block, int sky, float skyFactor, float ambient, float gamma, AtmosphereLook look,
			float weight) {
		float skyF = skyFactor * (1 + (look.skyLight() - 1) * weight);
		float blockF = 1.4F * (1 + (look.blockLight() - 1) * weight);
		float amb = look.ambient() >= 0 ? ambient + (look.ambient() - ambient) * weight : ambient;
		float crush = look.crush() * weight;
		float clamped = Math.max(look.gammaMin(), Math.min(look.gammaMax(), gamma));
		float bright = gamma + (clamped - gamma) * weight;
		float blockLevel = block / 15F;
		float skyLevel = sky / 15F;
		float blockBrightness = curve(blockLevel) * blockF;
		float skyBrightness = curve(skyLevel) * skyF;
		float mix = 0.9F * (2 * blockLevel - 1) * (2 * blockLevel - 1);
		float[] rgb = new float[3];
		for (int c = 0; c < 3; c++) {
			float tint = BLOCK_TINT[c] + (1 - BLOCK_TINT[c]) * mix;
			float value = amb + skyBrightness + tint * blockBrightness - crush;
			rgb[c] = Math.max(0, Math.min(1, value));
		}
		float max = Math.max(rgb[0], Math.max(rgb[1], rgb[2]));
		if (max > 0) {
			float inverted = 1 - max;
			float scaled = 1 - inverted * inverted * inverted * inverted;
			for (int c = 0; c < 3; c++) rgb[c] = rgb[c] + (rgb[c] * (scaled / max) - rgb[c]) * bright;
		}
		return rgb;
	}

	/** Grey value 0-1 (luminance) of {@link #color}. */
	public static float luminance(int block, int sky, float skyFactor, float ambient, float gamma, AtmosphereLook look,
			float weight) {
		float[] rgb = color(block, sky, skyFactor, ambient, gamma, look, weight);
		return 0.2126F * rgb[0] + 0.7152F * rgb[1] + 0.0722F * rgb[2];
	}

	private static float curve(float level) {
		return level / (4 - 3 * level);
	}
}
