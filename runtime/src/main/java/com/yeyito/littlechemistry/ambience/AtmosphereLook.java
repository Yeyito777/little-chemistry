package com.yeyito.littlechemistry.ambience;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.ArrayList;
import java.util.List;

/**
 * How a dimension looks: fog, sky, light, and a screen grade, faded in over {@code fade} seconds on arrival. Every field
 * defaults to "keep vanilla / the biome's own" ({@link #VANILLA}).
 *
 * @param fogColor      RGB fog (and with {@code SKY_FOG}, sky) colour, -1 keeps the biome's
 * @param fogStart      blocks where fog begins (0-1024)
 * @param fogEnd        blocks where fog is solid (2-1024), 0 keeps vanilla; fog only ever comes nearer than vanilla.
 *                      A thick fog has start 0 and a small end; a hazy one a start near the end
 * @param sky           VANILLA, FOG (the sky becomes the fog colour, no sun/moon/stars), or COLOR ({@code skyColor},
 *                      no sun/moon/stars)
 * @param skyColor      RGB for {@code COLOR} (also tints VANILLA when not -1)
 * @param clouds        whether clouds draw
 * @param skyLight      0-1 multiplier of sunlight/moonlight reaching the ground (0 = sky light lights nothing)
 * @param blockLight    0-2 multiplier of light from torches and glowing blocks
 * @param ambient       0-1 light every block gets (a floor), -1 keeps the dimension's
 * @param crush         0-0.5 darkness subtracted from every lit pixel (blacks crushed; 0.1 is already oppressive)
 * @param gammaMin      0-1 lowest Brightness setting allowed (0 Moody, 1 Bright): players' slider is clamped
 * @param gammaMax      0-1 highest Brightness allowed (a dark place: 0-0.3)
 * @param tint          ARGB colour washed over the view (alpha at most 0x80)
 * @param vignette      0-1 darkened edges
 * @param vignetteColor RGB of the vignette
 * @param grain         0-1 film grain
 * @param saturation    0-2 (1 vanilla)
 * @param contrast      0.5-2 (1 vanilla)
 * @param brightness    -0.5..0.5 added to the picture
 * @param fade          seconds the look takes to fade in after arrival (0-20)
 */
public record AtmosphereLook(int fogColor, float fogStart, float fogEnd, Sky sky, int skyColor, boolean clouds,
		float skyLight, float blockLight, float ambient, float crush, float gammaMin, float gammaMax, int tint,
		float vignette, int vignetteColor, float grain, float saturation, float contrast, float brightness, float fade) {
	public static final AtmosphereLook VANILLA = new AtmosphereLook(-1, 0, 0, Sky.VANILLA, -1, true, 1, 1, -1, 0, 0, 1,
			0, 0, 0, 0, 1, 1, 0, 2);
	public static final int MAX_TINT_ALPHA = 0x80;

	public enum Sky { VANILLA, FOG, COLOR }

	public AtmosphereLook {
		fogColor = AmbienceText.rgb(fogColor, "look fogColor");
		fogStart = AmbienceText.range(fogStart, 0, 1024, "look fogStart");
		if (fogEnd != 0) fogEnd = AmbienceText.range(fogEnd, 2, 1024, "look fogEnd (or 0 for vanilla)");
		if (fogEnd != 0 && fogStart >= fogEnd) ValidationProblems.report("look fogStart must be below fogEnd");
		if (sky == null) sky = Sky.VANILLA;
		skyColor = AmbienceText.rgb(skyColor, "look skyColor");
		if (sky == Sky.COLOR && skyColor < 0) ValidationProblems.report("look sky COLOR needs a skyColor");
		skyLight = AmbienceText.range(skyLight, 0, 1, "look skyLight");
		blockLight = AmbienceText.range(blockLight, 0, 2, "look blockLight");
		if (ambient != -1) ambient = AmbienceText.range(ambient, 0, 1, "look ambient (or -1)");
		crush = AmbienceText.range(crush, 0, 0.5F, "look crush");
		gammaMin = AmbienceText.range(gammaMin, 0, 1, "look gammaMin");
		gammaMax = AmbienceText.range(gammaMax, 0, 1, "look gammaMax");
		if (gammaMin > gammaMax) ValidationProblems.report("look gammaMin must be at most gammaMax");
		if ((tint >>> 24) > MAX_TINT_ALPHA) ValidationProblems.report("look tint alpha is capped at 0x80");
		vignette = AmbienceText.range(vignette, 0, 1, "look vignette");
		vignetteColor = Math.max(0, AmbienceText.rgb(vignetteColor, "look vignetteColor"));
		grain = AmbienceText.range(grain, 0, 1, "look grain");
		saturation = AmbienceText.range(saturation, 0, 2, "look saturation");
		contrast = AmbienceText.range(contrast, 0.5F, 2, "look contrast");
		brightness = AmbienceText.range(brightness, -0.5F, 0.5F, "look brightness");
		fade = AmbienceText.range(fade, 0, 20, "look fade");
	}

	public static AtmosphereLook vanilla() {
		return VANILLA;
	}

	/** Fog of {@code rgb} from {@code start} to {@code end} blocks. */
	public AtmosphereLook withFog(int rgb, float start, float end) {
		return new AtmosphereLook(rgb, start, end, sky, skyColor, clouds, skyLight, blockLight, ambient, crush, gammaMin,
				gammaMax, tint, vignette, vignetteColor, grain, saturation, contrast, brightness, fade);
	}

	/** The sky becomes the fog colour, with no sun, moon, stars, or clouds. */
	public AtmosphereLook withSkyHidden() {
		return new AtmosphereLook(fogColor, fogStart, fogEnd, Sky.FOG, skyColor, false, skyLight, blockLight, ambient,
				crush, gammaMin, gammaMax, tint, vignette, vignetteColor, grain, saturation, contrast, brightness, fade);
	}

	/** A flat sky of {@code rgb} without sun, moon, or stars. */
	public AtmosphereLook withSkyColor(int rgb) {
		return new AtmosphereLook(fogColor, fogStart, fogEnd, Sky.COLOR, rgb, clouds, skyLight, blockLight, ambient,
				crush, gammaMin, gammaMax, tint, vignette, vignetteColor, grain, saturation, contrast, brightness, fade);
	}

	public AtmosphereLook withClouds(boolean value) {
		return new AtmosphereLook(fogColor, fogStart, fogEnd, sky, skyColor, value, skyLight, blockLight, ambient, crush,
				gammaMin, gammaMax, tint, vignette, vignetteColor, grain, saturation, contrast, brightness, fade);
	}

	/** Light multipliers (sky 0-1, block 0-2), ambient floor (0-1 or -1), and crushed blacks (0-0.5). */
	public AtmosphereLook withLight(float sky1, float block, float ambientFloor, float crushBlacks) {
		return new AtmosphereLook(fogColor, fogStart, fogEnd, sky, skyColor, clouds, sky1, block, ambientFloor,
				crushBlacks, gammaMin, gammaMax, tint, vignette, vignetteColor, grain, saturation, contrast, brightness,
				fade);
	}

	/** Clamps the players' Brightness slider into {@code min..max} (0 Moody .. 1 Bright). */
	public AtmosphereLook withGamma(float min, float max) {
		return new AtmosphereLook(fogColor, fogStart, fogEnd, sky, skyColor, clouds, skyLight, blockLight, ambient, crush,
				min, max, tint, vignette, vignetteColor, grain, saturation, contrast, brightness, fade);
	}

	public AtmosphereLook withTint(int argb) {
		return new AtmosphereLook(fogColor, fogStart, fogEnd, sky, skyColor, clouds, skyLight, blockLight, ambient, crush,
				gammaMin, gammaMax, argb, vignette, vignetteColor, grain, saturation, contrast, brightness, fade);
	}

	public AtmosphereLook withVignette(float strength, int rgb) {
		return new AtmosphereLook(fogColor, fogStart, fogEnd, sky, skyColor, clouds, skyLight, blockLight, ambient, crush,
				gammaMin, gammaMax, tint, strength, rgb, grain, saturation, contrast, brightness, fade);
	}

	public AtmosphereLook withGrain(float value) {
		return new AtmosphereLook(fogColor, fogStart, fogEnd, sky, skyColor, clouds, skyLight, blockLight, ambient, crush,
				gammaMin, gammaMax, tint, vignette, vignetteColor, value, saturation, contrast, brightness, fade);
	}

	/** Colour grade: saturation 0-2, contrast 0.5-2, brightness -0.5..0.5. */
	public AtmosphereLook withGrade(float sat, float con, float bright) {
		return new AtmosphereLook(fogColor, fogStart, fogEnd, sky, skyColor, clouds, skyLight, blockLight, ambient, crush,
				gammaMin, gammaMax, tint, vignette, vignetteColor, grain, sat, con, bright, fade);
	}

	public AtmosphereLook withFade(float seconds) {
		return new AtmosphereLook(fogColor, fogStart, fogEnd, sky, skyColor, clouds, skyLight, blockLight, ambient, crush,
				gammaMin, gammaMax, tint, vignette, vignetteColor, grain, saturation, contrast, brightness, seconds);
	}

	public boolean isVanilla() {
		return !changesFog() && !changesLight() && !changesScreen();
	}

	public boolean changesFog() {
		return fogColor >= 0 || fogEnd > 0 || sky != Sky.VANILLA || skyColor >= 0 || !clouds;
	}

	public boolean changesLight() {
		return skyLight != 1 || blockLight != 1 || ambient >= 0 || crush > 0 || gammaMin > 0 || gammaMax < 1;
	}

	public boolean changesScreen() {
		return (tint >>> 24) > 0 || vignette > 0 || grain > 0 || saturation != 1 || contrast != 1 || brightness != 0;
	}

	/** Plain words for previews and listings. */
	public String describe() {
		List<String> parts = new ArrayList<>();
		if (fogEnd > 0) parts.add(String.format(java.util.Locale.ROOT, "fog %s %s-%s blocks",
				fogColor < 0 ? "biome colour" : hex(fogColor), AmbienceText.fmt(fogStart), AmbienceText.fmt(fogEnd)));
		else if (fogColor >= 0) parts.add("fog colour " + hex(fogColor));
		if (sky != Sky.VANILLA) parts.add(sky == Sky.FOG ? "sky hidden in fog" : "flat sky " + hex(skyColor));
		if (!clouds) parts.add("no clouds");
		if (skyLight != 1) parts.add("sky light x" + AmbienceText.fmt(skyLight));
		if (blockLight != 1) parts.add("block light x" + AmbienceText.fmt(blockLight));
		if (ambient >= 0) parts.add("ambient " + AmbienceText.fmt(ambient));
		if (crush > 0) parts.add("crush " + AmbienceText.fmt(crush));
		if (gammaMin > 0 || gammaMax < 1) {
			parts.add("brightness slider " + AmbienceText.fmt(gammaMin) + ".." + AmbienceText.fmt(gammaMax));
		}
		if ((tint >>> 24) > 0) parts.add(String.format(java.util.Locale.ROOT, "tint #%08x", tint));
		if (vignette > 0) parts.add("vignette " + AmbienceText.fmt(vignette) + " " + hex(vignetteColor));
		if (grain > 0) parts.add("grain " + AmbienceText.fmt(grain));
		if (saturation != 1 || contrast != 1 || brightness != 0) {
			parts.add("grade sat " + AmbienceText.fmt(saturation) + " con " + AmbienceText.fmt(contrast) + " bright "
					+ AmbienceText.fmt(brightness));
		}
		if (parts.isEmpty()) return "vanilla";
		parts.add("fades in over " + AmbienceText.fmt(fade) + " s");
		return String.join(", ", parts);
	}

	static String hex(int rgb) {
		return String.format(java.util.Locale.ROOT, "#%06x", rgb & 0xFFFFFF);
	}
}
