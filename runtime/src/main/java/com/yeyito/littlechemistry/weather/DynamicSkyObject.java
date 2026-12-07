package com.yeyito.littlechemistry.weather;

import com.yeyito.littlechemistry.content.ValidationProblems;

import static com.yeyito.littlechemistry.weather.DynamicPrecipitation.checkColor;
import static com.yeyito.littlechemistry.weather.DynamicPrecipitation.range;

/**
 * Something drawn in the sky, procedurally (no texture): a moon/sun/planet disc, aurora curtains, a comet, or a
 * meteor shower. Colours are 0xRRGGBB.
 *
 * <p>Placement: {@code elevation} (-90..90 degrees above the horizon) and {@code azimuth} (0 north, 90 east, 180 south,
 * 270 west). {@code motion} says how it moves: {@code FIXED} stays put, {@code STARS} turns with the stars (rises and
 * sets each night), {@code SUN}/{@code MOON} ride along with the sun or moon (the elevation/azimuth are then an offset
 * from it), {@code ORBIT} circles the sky every {@code orbitDays} Minecraft days.</p>
 *
 * @param size       angular radius in degrees (vanilla moon is about 5, sun 8); aurora: vertical extent 5-60;
 *                   comet: tail length 5-60; meteors: streak length 2-30
 * @param color      main colour (aurora: lower edge; meteors: streaks)
 * @param secondary  second colour (body: pattern/band colour; aurora: upper edge; comet: tail)
 * @param glow       halo strength 0-2
 * @param brightness 0-1.5 overall
 * @param phase      0 full (lit towards you) .. 0.5 new (dark) .. 1 full again; bodies only
 * @param pattern    surface detail of a body
 * @param ring       ring colour of a body, -1 for none
 * @param rate       aurora: ripple speed 0.1-4; meteors: per minute 1-120; comet/body: ignored
 * @param seed       varies the pattern, curtains, and meteors
 */
public record DynamicSkyObject(
		Kind kind,
		int color,
		int secondary,
		float size,
		float elevation,
		float azimuth,
		Motion motion,
		float orbitDays,
		float glow,
		float brightness,
		float phase,
		Pattern pattern,
		int ring,
		float rate,
		Visibility visibility,
		int seed
) {
	public static final int MAX_PER_LIST = 4;

	public enum Kind { BODY, AURORA, COMET, METEORS }

	public enum Motion { FIXED, STARS, SUN, MOON, ORBIT }

	public enum Pattern { PLAIN, CRATERS, BANDS, SPOTS, SWIRLS }

	public enum Visibility { ALWAYS, NIGHT, DAY }

	public DynamicSkyObject {
		if (kind == null) kind = Kind.BODY;
		if (motion == null) motion = Motion.FIXED;
		if (pattern == null) pattern = Pattern.PLAIN;
		if (visibility == null) visibility = Visibility.ALWAYS;
		color = checkColor(color, "Sky object colour");
		secondary = checkColor(secondary, "Sky object secondary colour");
		if (ring != -1) ring = checkColor(ring, "Sky object ring colour");
		float maxSize = kind == Kind.BODY ? 40 : 60;
		size = range(size, kind == Kind.BODY ? 0.5F : 2, maxSize, kind.name().toLowerCase(java.util.Locale.ROOT) + " size");
		elevation = range(elevation, -90, 90, "Sky object elevation");
		if (!Float.isFinite(azimuth)) {
			ValidationProblems.report("Sky object azimuth must be a number");
			azimuth = 0;
		}
		azimuth = ((azimuth % 360) + 360) % 360;
		if (motion == Motion.ORBIT) orbitDays = range(orbitDays, 0.05F, 365, "Sky object orbitDays");
		glow = range(glow, 0, 2, "Sky object glow");
		brightness = range(brightness, 0, 1.5F, "Sky object brightness");
		phase = range(phase, 0, 1, "Sky object phase");
		rate = switch (kind) {
			case AURORA -> range(rate, 0.1F, 4, "Aurora rate");
			case METEORS -> range(rate, 1, 120, "Meteors per minute");
			default -> rate;
		};
	}

	/** A moon-like body: grey craters by default. */
	public static DynamicSkyObject moon(int color, float size) {
		return new DynamicSkyObject(Kind.BODY, color, darker(color), size, 35, 120, Motion.STARS, 0, 0.3F, 1, 0,
				Pattern.CRATERS, -1, 0, Visibility.ALWAYS, 0);
	}

	/** A glowing sun-like body. */
	public static DynamicSkyObject sun(int color, float size) {
		return new DynamicSkyObject(Kind.BODY, color, color, size, 45, 90, Motion.FIXED, 0, 1.2F, 1.2F, 0,
				Pattern.PLAIN, -1, 0, Visibility.ALWAYS, 0);
	}

	/** A banded planet. */
	public static DynamicSkyObject planet(int color, int bandColor, float size) {
		return new DynamicSkyObject(Kind.BODY, color, bandColor, size, 25, 200, Motion.STARS, 0, 0.2F, 1, 0.15F,
				Pattern.BANDS, -1, 0, Visibility.ALWAYS, 0);
	}

	/** Aurora curtains, {@code lower} colour at the bottom fading to {@code upper} at the top; best at night. */
	public static DynamicSkyObject aurora(int lower, int upper) {
		return new DynamicSkyObject(Kind.AURORA, lower, upper, 25, 35, 0, Motion.FIXED, 0, 0, 1, 0, Pattern.PLAIN, -1,
				1, Visibility.NIGHT, 0);
	}

	/** A comet with its head at the placement and a {@code tailLength}-degree tail. */
	public static DynamicSkyObject comet(int head, int tail, float tailLength) {
		return new DynamicSkyObject(Kind.COMET, head, tail, tailLength, 40, 250, Motion.STARS, 0, 0.6F, 1, 0,
				Pattern.PLAIN, -1, 0, Visibility.NIGHT, 0);
	}

	/** A meteor shower radiating from the placement, {@code perMinute} streaks. */
	public static DynamicSkyObject meteors(int color, float perMinute) {
		return new DynamicSkyObject(Kind.METEORS, color, color, 10, 60, 45, Motion.FIXED, 0, 0, 1, 0, Pattern.PLAIN,
				-1, perMinute, Visibility.NIGHT, 0);
	}

	public DynamicSkyObject at(float elevationDegrees, float azimuthDegrees) {
		return new DynamicSkyObject(kind, color, secondary, size, elevationDegrees, azimuthDegrees, motion, orbitDays,
				glow, brightness, phase, pattern, ring, rate, visibility, seed);
	}

	public DynamicSkyObject withMotion(Motion value) {
		return new DynamicSkyObject(kind, color, secondary, size, elevation, azimuth, value, orbitDays, glow,
				brightness, phase, pattern, ring, rate, visibility, seed);
	}

	/** Circles the sky once every {@code days} Minecraft days. */
	public DynamicSkyObject orbiting(float days) {
		return new DynamicSkyObject(kind, color, secondary, size, elevation, azimuth, Motion.ORBIT, days, glow,
				brightness, phase, pattern, ring, rate, visibility, seed);
	}

	public DynamicSkyObject withSecondary(int value) {
		return new DynamicSkyObject(kind, color, value, size, elevation, azimuth, motion, orbitDays, glow, brightness,
				phase, pattern, ring, rate, visibility, seed);
	}

	public DynamicSkyObject withSize(float value) {
		return new DynamicSkyObject(kind, color, secondary, value, elevation, azimuth, motion, orbitDays, glow,
				brightness, phase, pattern, ring, rate, visibility, seed);
	}

	public DynamicSkyObject withGlow(float value) {
		return new DynamicSkyObject(kind, color, secondary, size, elevation, azimuth, motion, orbitDays, value,
				brightness, phase, pattern, ring, rate, visibility, seed);
	}

	public DynamicSkyObject withBrightness(float value) {
		return new DynamicSkyObject(kind, color, secondary, size, elevation, azimuth, motion, orbitDays, glow, value,
				phase, pattern, ring, rate, visibility, seed);
	}

	public DynamicSkyObject withPhase(float value) {
		return new DynamicSkyObject(kind, color, secondary, size, elevation, azimuth, motion, orbitDays, glow,
				brightness, value, pattern, ring, rate, visibility, seed);
	}

	public DynamicSkyObject withPattern(Pattern value) {
		return new DynamicSkyObject(kind, color, secondary, size, elevation, azimuth, motion, orbitDays, glow,
				brightness, phase, value, ring, rate, visibility, seed);
	}

	public DynamicSkyObject withRing(int value) {
		return new DynamicSkyObject(kind, color, secondary, size, elevation, azimuth, motion, orbitDays, glow,
				brightness, phase, pattern, value, rate, visibility, seed);
	}

	public DynamicSkyObject withRate(float value) {
		return new DynamicSkyObject(kind, color, secondary, size, elevation, azimuth, motion, orbitDays, glow,
				brightness, phase, pattern, ring, value, visibility, seed);
	}

	public DynamicSkyObject visible(Visibility value) {
		return new DynamicSkyObject(kind, color, secondary, size, elevation, azimuth, motion, orbitDays, glow,
				brightness, phase, pattern, ring, rate, value, seed);
	}

	public DynamicSkyObject withSeed(int value) {
		return new DynamicSkyObject(kind, color, secondary, size, elevation, azimuth, motion, orbitDays, glow,
				brightness, phase, pattern, ring, rate, visibility, value);
	}

	private static int darker(int color) {
		int r = (color >> 16 & 255) * 3 / 5;
		int g = (color >> 8 & 255) * 3 / 5;
		int b = (color & 255) * 3 / 5;
		return r << 16 | g << 8 | b;
	}
}
