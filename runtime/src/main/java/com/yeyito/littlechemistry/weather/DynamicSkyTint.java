package com.yeyito.littlechemistry.weather;

import static com.yeyito.littlechemistry.weather.DynamicPrecipitation.checkColor;
import static com.yeyito.littlechemistry.weather.DynamicPrecipitation.range;

/**
 * How a weather event changes the sky, fog, clouds, stars, sun, moon, and daylight while it is on. Every colour is
 * 0xRRGGBB; every strength is 0-1 (0 keeps vanilla, 1 is fully the colour). Start from {@link #none()}.
 *
 * @param fogDistance   where fog fully hides terrain, in blocks (8-512; 0 keeps vanilla). Thick fog bank 12-24,
 *                      sandstorm 24-48, haze 96-160
 * @param stars         star brightness 0-1 (-1 keeps vanilla; 1 shows them even by day)
 * @param starColor     star tint (0xFFFFFF keeps white)
 * @param sunColor      sun tint (0xFFFFFF keeps it); {@code sunAlpha} 0 hides the sun
 * @param moonColor     moon tint (a blood moon is 0xFF2A1A)
 * @param moonScale     moon size multiplier 0.5-4
 * @param light         daylight multiplier 0.1-1.5 (1 keeps vanilla; an ash fall 0.4)
 * @param lightColor    tint of sky light on the world (0xFFFFFF keeps it), applied with {@code lightStrength}
 * @param flashColor    colour of sky flashes (lightning-like), shown {@code flashesPerMinute} times a minute (0-30)
 */
public record DynamicSkyTint(
		int skyColor, float skyStrength,
		int fogColor, float fogStrength, float fogDistance,
		int cloudColor, float cloudStrength, float cloudOpacity,
		float stars, int starColor,
		int sunColor, float sunAlpha,
		int moonColor, float moonAlpha, float moonScale,
		float light, int lightColor, float lightStrength,
		int flashColor, float flashesPerMinute
) {
	public DynamicSkyTint {
		skyColor = checkColor(skyColor, "Sky colour");
		skyStrength = range(skyStrength, 0, 1, "Sky strength");
		fogColor = checkColor(fogColor, "Fog colour");
		fogStrength = range(fogStrength, 0, 1, "Fog strength");
		if (fogDistance != 0) fogDistance = range(fogDistance, 8, 512, "Fog distance");
		cloudColor = checkColor(cloudColor, "Cloud colour");
		cloudStrength = range(cloudStrength, 0, 1, "Cloud strength");
		cloudOpacity = range(cloudOpacity, 0, 1, "Cloud opacity");
		if (stars != -1) stars = range(stars, 0, 1, "Star brightness");
		starColor = checkColor(starColor, "Star colour");
		sunColor = checkColor(sunColor, "Sun colour");
		sunAlpha = range(sunAlpha, 0, 1, "Sun alpha");
		moonColor = checkColor(moonColor, "Moon colour");
		moonAlpha = range(moonAlpha, 0, 1, "Moon alpha");
		moonScale = range(moonScale, 0.5F, 4, "Moon scale");
		light = range(light, 0.1F, 1.5F, "Light");
		lightColor = checkColor(lightColor, "Light colour");
		lightStrength = range(lightStrength, 0, 1, "Light strength");
		flashColor = checkColor(flashColor, "Flash colour");
		flashesPerMinute = range(flashesPerMinute, 0, 30, "Flashes per minute");
	}

	/** Vanilla sky: nothing changed. */
	public static DynamicSkyTint none() {
		return new DynamicSkyTint(0, 0, 0, 0, 0, 0xFFFFFF, 0, 1, -1, 0xFFFFFF, 0xFFFFFF, 1, 0xFFFFFF, 1, 1, 1,
				0xFFFFFF, 0, 0xFFFFFF, 0);
	}

	/** Sky dome colour. */
	public DynamicSkyTint withSky(int color, float strength) {
		return new DynamicSkyTint(color, strength, fogColor, fogStrength, fogDistance, cloudColor, cloudStrength,
				cloudOpacity, stars, starColor, sunColor, sunAlpha, moonColor, moonAlpha, moonScale, light, lightColor,
				lightStrength, flashColor, flashesPerMinute);
	}

	/** Horizon/fog colour and how near the fog closes in ({@code distance} blocks, 0 keeps vanilla). */
	public DynamicSkyTint withFog(int color, float strength, float distance) {
		return new DynamicSkyTint(skyColor, skyStrength, color, strength, distance, cloudColor, cloudStrength,
				cloudOpacity, stars, starColor, sunColor, sunAlpha, moonColor, moonAlpha, moonScale, light, lightColor,
				lightStrength, flashColor, flashesPerMinute);
	}

	/** Cloud colour and opacity (0 clears the clouds away, 1 keeps them). */
	public DynamicSkyTint withClouds(int color, float strength, float opacity) {
		return new DynamicSkyTint(skyColor, skyStrength, fogColor, fogStrength, fogDistance, color, strength, opacity,
				stars, starColor, sunColor, sunAlpha, moonColor, moonAlpha, moonScale, light, lightColor, lightStrength,
				flashColor, flashesPerMinute);
	}

	/** Star brightness (0-1, -1 keeps vanilla) and tint. */
	public DynamicSkyTint withStars(float brightness, int color) {
		return new DynamicSkyTint(skyColor, skyStrength, fogColor, fogStrength, fogDistance, cloudColor, cloudStrength,
				cloudOpacity, brightness, color, sunColor, sunAlpha, moonColor, moonAlpha, moonScale, light, lightColor,
				lightStrength, flashColor, flashesPerMinute);
	}

	/** Sun tint and visibility (alpha 0 hides it). */
	public DynamicSkyTint withSun(int color, float alpha) {
		return new DynamicSkyTint(skyColor, skyStrength, fogColor, fogStrength, fogDistance, cloudColor, cloudStrength,
				cloudOpacity, stars, starColor, color, alpha, moonColor, moonAlpha, moonScale, light, lightColor,
				lightStrength, flashColor, flashesPerMinute);
	}

	/** Moon tint, visibility, and size (a blood moon: 0xFF2A1A, 1, 1.6). */
	public DynamicSkyTint withMoon(int color, float alpha, float scale) {
		return new DynamicSkyTint(skyColor, skyStrength, fogColor, fogStrength, fogDistance, cloudColor, cloudStrength,
				cloudOpacity, stars, starColor, sunColor, sunAlpha, color, alpha, scale, light, lightColor, lightStrength,
				flashColor, flashesPerMinute);
	}

	/** Daylight multiplier (0.1-1.5) and the colour sky light casts on the world. */
	public DynamicSkyTint withLight(float multiplier, int color, float strength) {
		return new DynamicSkyTint(skyColor, skyStrength, fogColor, fogStrength, fogDistance, cloudColor, cloudStrength,
				cloudOpacity, stars, starColor, sunColor, sunAlpha, moonColor, moonAlpha, moonScale, multiplier, color,
				strength, flashColor, flashesPerMinute);
	}

	/** Lightning-like sky flashes. */
	public DynamicSkyTint withFlashes(int color, float perMinute) {
		return new DynamicSkyTint(skyColor, skyStrength, fogColor, fogStrength, fogDistance, cloudColor, cloudStrength,
				cloudOpacity, stars, starColor, sunColor, sunAlpha, moonColor, moonAlpha, moonScale, light, lightColor,
				lightStrength, color, perMinute);
	}
}
