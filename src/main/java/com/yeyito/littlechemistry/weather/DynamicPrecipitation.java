package com.yeyito.littlechemistry.weather;

import com.yeyito.littlechemistry.content.DynamicParticleType;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.ValidationProblems;

/**
 * What falls during a weather event. {@code style} draws vanilla-like falling columns around the camera: {@code RAIN}
 * (fast straight streaks) or {@code SNOW} (slow drifting flakes), {@code NONE} for particles only. The columns use
 * vanilla's rain or snow texture tinted by {@code color}, or {@code texture} (a tileable strip, 8-64 px wide and 16-256
 * tall, drawn white-on-transparent so the colour tints it). Particles fall in addition (or instead) and may be a vanilla
 * particle name ({@code "white_ash"}, {@code "ash"}, {@code "snowflake"}) or {@code custom:<id>} of this content.
 *
 * @param color            0xRRGGBB tint of the columns
 * @param opacity          column alpha 0.05-1
 * @param density          fraction of columns that carry precipitation 0.05-1 (1 = vanilla rain)
 * @param speed            fall-speed multiplier 0.1-4 (1 = vanilla rain or snow)
 * @param wind             slant in blocks sideways per block fallen, -2..2 (blizzards 0.6-1.2)
 * @param width            column width multiplier 0.25-3
 * @param glow             drawn full-bright (embers, glowing spores)
 * @param particle         null, a vanilla particle name, or {@code custom:<id>}
 * @param particlesPerTick 0-64 particles spawned around the camera each tick (1-6 is light, 20+ is a storm)
 * @param particleFall     downward speed given to spawned particles, blocks per tick 0-2
 * @param ground           null or a particle spawned on exposed ground (splashes, sizzles, puffs of ash)
 * @param groundPerTick    0-16 ground particles per tick
 * @param replaceVanilla   hide vanilla rain/snow where this falls (default true)
 */
public record DynamicPrecipitation(
		Style style,
		DynamicTextureSpec texture,
		int color,
		float opacity,
		float density,
		float speed,
		float wind,
		float width,
		boolean glow,
		String particle,
		int particlesPerTick,
		float particleFall,
		String ground,
		int groundPerTick,
		boolean replaceVanilla
) {
	public enum Style { RAIN, SNOW, NONE }

	public DynamicPrecipitation {
		if (style == null) style = Style.RAIN;
		color = checkColor(color, "Precipitation colour");
		opacity = range(opacity, 0.05F, 1, "Precipitation opacity");
		density = range(density, 0.05F, 1, "Precipitation density");
		speed = range(speed, 0.1F, 4, "Precipitation speed");
		wind = range(wind, -2, 2, "Precipitation wind");
		width = range(width, 0.25F, 3, "Precipitation width");
		particle = particle(particle, "Precipitation particle");
		ground = particle(ground, "Ground particle");
		if (particlesPerTick < 0 || particlesPerTick > 64) {
			ValidationProblems.report("Precipitation particlesPerTick must be 0-64");
			particlesPerTick = Math.clamp(particlesPerTick, 0, 64);
		}
		if (groundPerTick < 0 || groundPerTick > 16) {
			ValidationProblems.report("Precipitation groundPerTick must be 0-16");
			groundPerTick = Math.clamp(groundPerTick, 0, 16);
		}
		particleFall = range(particleFall, 0, 2, "Precipitation particleFall");
		if (particle == null) particlesPerTick = 0;
		if (ground == null) groundPerTick = 0;
		if (texture != null) {
			if (texture.width() < 8 || texture.width() > 64 || texture.height() < 16 || texture.height() > 256) {
				ValidationProblems.report("A precipitation texture is 8-64 px wide and 16-256 px tall (vanilla rain is 64x256)");
			}
		}
		if (style == Style.NONE && particlesPerTick == 0 && groundPerTick == 0) {
			ValidationProblems.report("Precipitation with style NONE needs particles");
		}
	}

	/** Vanilla-like rain columns tinted {@code color} (0xRRGGBB). */
	public static DynamicPrecipitation rain(int color) {
		return new DynamicPrecipitation(Style.RAIN, null, color, 1, 1, 1, 0, 1, false, null, 0, 0.3F, null, 0, true);
	}

	/** Vanilla-like snow columns tinted {@code color} (ash fall: grey, slow). */
	public static DynamicPrecipitation snow(int color) {
		return new DynamicPrecipitation(Style.SNOW, null, color, 1, 1, 1, 0, 1, false, null, 0, 0.1F, null, 0, true);
	}

	/** Only particles fall: {@code particle} is a vanilla particle name or {@code custom:<id>}. */
	public static DynamicPrecipitation particles(String particle, int perTick) {
		return new DynamicPrecipitation(Style.NONE, null, 0xFFFFFF, 1, 1, 1, 0, 1, false, particle, perTick, 0.3F,
				null, 0, false);
	}

	public DynamicPrecipitation withTexture(DynamicTextureSpec value) {
		return new DynamicPrecipitation(style, value, color, opacity, density, speed, wind, width, glow, particle,
				particlesPerTick, particleFall, ground, groundPerTick, replaceVanilla);
	}

	public DynamicPrecipitation withOpacity(float value) {
		return new DynamicPrecipitation(style, texture, color, value, density, speed, wind, width, glow, particle,
				particlesPerTick, particleFall, ground, groundPerTick, replaceVanilla);
	}

	public DynamicPrecipitation withDensity(float value) {
		return new DynamicPrecipitation(style, texture, color, opacity, value, speed, wind, width, glow, particle,
				particlesPerTick, particleFall, ground, groundPerTick, replaceVanilla);
	}

	public DynamicPrecipitation withSpeed(float value) {
		return new DynamicPrecipitation(style, texture, color, opacity, density, value, wind, width, glow, particle,
				particlesPerTick, particleFall, ground, groundPerTick, replaceVanilla);
	}

	public DynamicPrecipitation withWind(float value) {
		return new DynamicPrecipitation(style, texture, color, opacity, density, speed, value, width, glow, particle,
				particlesPerTick, particleFall, ground, groundPerTick, replaceVanilla);
	}

	public DynamicPrecipitation withWidth(float value) {
		return new DynamicPrecipitation(style, texture, color, opacity, density, speed, wind, value, glow, particle,
				particlesPerTick, particleFall, ground, groundPerTick, replaceVanilla);
	}

	public DynamicPrecipitation glowing() {
		return new DynamicPrecipitation(style, texture, color, opacity, density, speed, wind, width, true, particle,
				particlesPerTick, particleFall, ground, groundPerTick, replaceVanilla);
	}

	/** Particles falling with the columns ({@code fall} blocks per tick downward). */
	public DynamicPrecipitation withParticles(String value, int perTick, float fall) {
		return new DynamicPrecipitation(style, texture, color, opacity, density, speed, wind, width, glow, value,
				perTick, fall, ground, groundPerTick, replaceVanilla);
	}

	/** Particles popping on exposed ground (splashes, sizzling, dust puffs). */
	public DynamicPrecipitation withGroundParticles(String value, int perTick) {
		return new DynamicPrecipitation(style, texture, color, opacity, density, speed, wind, width, glow, particle,
				particlesPerTick, particleFall, value, perTick, replaceVanilla);
	}

	/** Keep vanilla rain/snow visible underneath (default: this precipitation replaces it where it falls). */
	public DynamicPrecipitation overVanilla() {
		return new DynamicPrecipitation(style, texture, color, opacity, density, speed, wind, width, glow, particle,
				particlesPerTick, particleFall, ground, groundPerTick, false);
	}

	static int checkColor(int value, String what) {
		if (value < 0 || value > 0xFFFFFF) {
			ValidationProblems.report(what + " must be 0xRRGGBB");
			return value & 0xFFFFFF;
		}
		return value;
	}

	static float range(float value, float min, float max, String what) {
		if (!Float.isFinite(value) || value < min || value > max) {
			ValidationProblems.report(what + " must be " + min + " to " + max + " (was " + value + ")");
			return Float.isFinite(value) ? Math.clamp(value, min, max) : min;
		}
		return value;
	}

	static String particle(String value, String what) {
		if (value == null) return null;
		value = value.strip();
		if (value.isEmpty()) return null;
		if (value.startsWith("custom:")) {
			if (!value.substring(7).matches("[a-z][a-z0-9_]{0,31}")) {
				ValidationProblems.report(what + ": invalid custom particle reference " + value);
			}
			return value;
		}
		try {
			DynamicParticleType.requireVanilla(value);
		} catch (RuntimeException invalid) {
			ValidationProblems.report(what + ": " + invalid.getMessage());
		}
		return value;
	}
}
