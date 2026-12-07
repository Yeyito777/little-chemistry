package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;

/**
 * A realm's sky and light.
 *
 * @param skylight     open to the sky (sunlight, a sky, weather) or enclosed (no sunlight, a rock ceiling; light only
 *                     from {@code ambientLight}, glowing blocks, and lava/fluids that glow)
 * @param skybox       how the sky is drawn when open (OVERWORLD with sun/moon/stars, END starfield, NONE)
 * @param fixedTime    -1 for a day/night cycle, else the time of day held forever (0 sunrise, 6000 noon, 12000 sunset,
 *                     18000 midnight)
 * @param dayMinutes   real minutes per full day when cycling (2-240; vanilla 20)
 * @param ambientLight 0-1 light every block gets regardless of sources (vanilla overworld 0, nether 0.1; an enclosed
 *                     realm you can see in without torches 0.4-0.6)
 * @param cloudHeight  y of the cloud layer (vanilla 192.33)
 */
public record DynamicRealmSky(boolean skylight, DynamicSkybox skybox, int fixedTime, float dayMinutes, float ambientLight,
		float cloudHeight) {
	public DynamicRealmSky {
		if (skybox == null) skybox = skylight ? DynamicSkybox.OVERWORLD : DynamicSkybox.NONE;
		if (fixedTime < -1 || fixedTime >= 24000) ValidationProblems.report("fixedTime must be -1 (cycle) or 0-23999");
		if (!(dayMinutes >= 2 && dayMinutes <= 240)) ValidationProblems.report("dayMinutes must be 2-240");
		if (!(ambientLight >= 0 && ambientLight <= 1)) ValidationProblems.report("ambientLight must be 0-1");
		if (!(cloudHeight >= -64 && cloudHeight <= 400)) ValidationProblems.report("cloudHeight must be -64..400");
		if (!skylight && skybox != DynamicSkybox.NONE) {
			ValidationProblems.report("An enclosed realm (no skylight) has skybox NONE");
		}
	}

	/** Open sky with a vanilla-paced day/night cycle. */
	public static DynamicRealmSky open() {
		return new DynamicRealmSky(true, DynamicSkybox.OVERWORLD, -1, 20, 0, 192.33F);
	}

	/** No sky: a dark enclosed world lit by {@code ambientLight} (0-1) and glowing things. */
	public static DynamicRealmSky enclosed(float ambientLight) {
		return new DynamicRealmSky(false, DynamicSkybox.NONE, -1, 20, ambientLight, 192.33F);
	}

	/** Time of day held forever (0 sunrise, 6000 noon, 12000 sunset, 18000 midnight). */
	public DynamicRealmSky withFixedTime(int ticks) {
		return new DynamicRealmSky(skylight, skybox, ticks, dayMinutes, ambientLight, cloudHeight);
	}

	/** Real minutes per day/night cycle. */
	public DynamicRealmSky withDayMinutes(float minutes) {
		return new DynamicRealmSky(skylight, skybox, fixedTime, minutes, ambientLight, cloudHeight);
	}

	public DynamicRealmSky withSkybox(DynamicSkybox value) {
		return new DynamicRealmSky(skylight, value, fixedTime, dayMinutes, ambientLight, cloudHeight);
	}

	public DynamicRealmSky withAmbientLight(float value) {
		return new DynamicRealmSky(skylight, skybox, fixedTime, dayMinutes, value, cloudHeight);
	}

	public DynamicRealmSky withCloudHeight(float value) {
		return new DynamicRealmSky(skylight, skybox, fixedTime, dayMinutes, ambientLight, value);
	}
}
