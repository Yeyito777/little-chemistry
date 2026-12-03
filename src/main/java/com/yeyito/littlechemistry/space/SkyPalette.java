package com.yeyito.littlechemistry.space;

/**
 * How the sky changes with altitude, as pure functions of the vanilla value and the altitude so they can be tested.
 * Daylight zenith colours run troposphere blue, deep blue, indigo-violet, black; the horizon haze brightens into a
 * glowing band before fading; stars come out in daylight; clouds fall away; the planet clears of haze.
 */
public final class SkyPalette {
	/** Altitude progress keyframes for the daylight zenith colour (linear RGB-ish sRGB values). */
	private static final double[] SKY_T = {0.0, 0.08, 0.22, 0.40, 0.58, 0.75, 0.90, 1.0};
	private static final double[][] SKY = {
			{0.47, 0.65, 1.00},
			{0.36, 0.56, 1.00},
			{0.20, 0.38, 0.92},
			{0.10, 0.18, 0.62},
			{0.06, 0.07, 0.34},
			{0.035, 0.025, 0.16},
			{0.012, 0.010, 0.05},
			{0.0, 0.0, 0.006},
	};
	private static final double[] FOG_T = {0.0, 0.10, 0.28, 0.45, 0.62, 0.80, 1.0};
	private static final double[][] FOG = {
			{0.75, 0.85, 1.00},
			{0.66, 0.80, 1.00},
			{0.52, 0.68, 1.00},
			{0.30, 0.42, 0.80},
			{0.12, 0.14, 0.38},
			{0.03, 0.03, 0.10},
			{0.0, 0.0, 0.006},
	};

	private SkyPalette() {
	}

	/** Daylight factor 0..1 recovered from a vanilla colour (it already encodes time of day and weather). */
	static double daylight(float r, float g, float b, double noonMax) {
		return Math.clamp(Math.max(r, Math.max(g, b)) / noonMax, 0.0, 1.0);
	}

	public static float[] sky(float r, float g, float b, double t) {
		return blend(r, g, b, t, SKY_T, SKY, 1.0);
	}

	public static float[] fog(float r, float g, float b, double t) {
		return blend(r, g, b, t, FOG_T, FOG, 1.0);
	}

	private static float[] blend(float r, float g, float b, double t, double[] keys, double[][] colors, double noonMax) {
		if (!(t > 0.0)) return new float[] {r, g, b};
		double[] target = sample(keys, colors, t);
		double day = daylight(r, g, b, noonMax);
		double weight = SpaceAltitude.smoothstep(0.0, 0.1, t);
		return new float[] {
				(float) (r + (target[0] * day - r) * weight),
				(float) (g + (target[1] * day - g) * weight),
				(float) (b + (target[2] * day - b) * weight),
		};
	}

	static double[] sample(double[] keys, double[][] colors, double t) {
		if (t <= keys[0]) return colors[0];
		for (int i = 1; i < keys.length; i++) {
			if (t <= keys[i]) {
				double f = (t - keys[i - 1]) / (keys[i] - keys[i - 1]);
				f = f * f * (3 - 2 * f);
				double[] a = colors[i - 1];
				double[] c = colors[i];
				return new double[] {a[0] + (c[0] - a[0]) * f, a[1] + (c[1] - a[1]) * f, a[2] + (c[2] - a[2]) * f};
			}
		}
		return colors[colors.length - 1];
	}

	/** Stars appear in daylight from about 100k up and shine fully in space, day or night. */
	public static float starBrightness(float vanilla, double t) {
		double daylightStars = SpaceAltitude.smoothstep(0.55, 0.95, t);
		return (float) Math.clamp(Math.max(vanilla + vanilla * t, daylightStars), 0.0, 1.0);
	}

	/** Sunrise and sunset glow belongs to the lower atmosphere. */
	public static float sunsetAlpha(float vanilla, double t) {
		return (float) (vanilla * (1.0 - SpaceAltitude.smoothstep(0.2, 0.55, t)));
	}

	/** Clouds fall away below as the player climbs past them. */
	public static float cloudAlpha(float vanilla, double y) {
		return (float) (vanilla * (1.0 - SpaceAltitude.smoothstep(900.0, 3_000.0, y)));
	}

	/** The vanilla sun shrinks slightly and sharpens in thin air; the shader adds the glare. */
	public static float sunScale(double t) {
		return (float) (1.0 - 0.3 * SpaceAltitude.smoothstep(0.3, 0.9, t));
	}

	/**
	 * How much of the planet shows through the haze: none at the build top (the planet below is then exactly the fog
	 * colour, so the hand-over is invisible), then clearing quickly at first and more slowly up to about 30k, evenly in
	 * log height, so the ground stays faintly visible below from the first few hundred blocks up. The shader also keeps
	 * the planet in fog right where the real terrain fades out, so the two meet without a seam.
	 */
	public static double clarity(double y) {
		if (!(y > SpaceAltitude.ATMOSPHERE_START_Y)) return 0.0;
		double u = Math.clamp(Math.log(y / SpaceAltitude.ATMOSPHERE_START_Y)
				/ Math.log(30_000.0 / SpaceAltitude.ATMOSPHERE_START_Y), 0.0, 1.0);
		return 1.0 - (1.0 - u) * (1.0 - u);
	}

	/** Weight of the computed atmosphere glow over the vanilla sky. */
	public static double glow(double t) {
		return SpaceAltitude.smoothstep(0.1, 0.55, t);
	}

	/** Overall strength of the space pass: off at and below the build top, full a few dozen blocks above it. */
	public static double strength(double y) {
		return SpaceAltitude.smoothstep(SpaceAltitude.ATMOSPHERE_START_Y, SpaceAltitude.ATMOSPHERE_START_Y + 60.0, y);
	}
}
