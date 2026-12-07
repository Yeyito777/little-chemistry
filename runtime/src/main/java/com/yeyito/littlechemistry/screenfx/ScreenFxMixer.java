package com.yeyito.littlechemistry.screenfx;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure maths shared by the client renderer and the headless preview: envelopes, pulse, shake noise, and how several
 * running effects stack into one frame. Stacking: shake and roll add (capped), FOV multiplies (capped), tints,
 * vignettes, overlays and fogs draw in start order, blur/distortion/aberration take the strongest, and the colour grade
 * multiplies saturation/contrast and adds brightness.
 */
public final class ScreenFxMixer {
	/** Degrees of camera rotation at shake strength 1. */
	public static final float SHAKE_PITCH_DEGREES = 3.0F;
	public static final float SHAKE_YAW_DEGREES = 3.0F;
	public static final float SHAKE_ROLL_DEGREES = 2.0F;
	/** Strong flashes (alpha >= 0.3 arriving within 0.15 s) allowed per second before the rest are dimmed. */
	public static final int MAX_FLASHES_PER_SECOND = 3;
	public static final float LIMITED_FLASH_SCALE = 0.25F;

	private ScreenFxMixer() {
	}

	/** One effect contributing to a frame. */
	public record Layer(String content, DynamicScreenEffect effect, float weight, long seed) {
	}

	public record Vignette(int rgb, float strength) {
	}

	public record Overlay(String content, String overlay, float alpha) {
	}

	public record Fog(int rgb, float start, float end, float weight) {
	}

	/** Everything the renderer applies this frame. Neutral values mean "do nothing". */
	public record Frame(float shakePitch, float shakeYaw, float roll, float fovScale, List<Integer> tints,
			List<Vignette> vignettes, List<Overlay> overlays, float blur, float distortion, float distortionSpeed,
			float saturation, float contrast, float brightness, float aberration, List<Fog> fogs) {
		public static final Frame NEUTRAL = new Frame(0, 0, 0, 1, List.of(), List.of(), List.of(), 0, 0, 1, 1, 1, 0, 0,
				List.of());

		public boolean needsPost() {
			return blur > 0.05F || distortion > 0.001F || Math.abs(saturation - 1) > 0.002F
					|| Math.abs(contrast - 1) > 0.002F || Math.abs(brightness) > 0.002F || aberration > 0.001F;
		}

		public boolean moves() {
			return shakePitch != 0 || shakeYaw != 0 || roll != 0;
		}
	}

	/**
	 * A played effect's envelope {@code t} seconds after it started: rises over attack, holds, falls over release.
	 * Returns a negative value once it has finished.
	 */
	public static float played(DynamicScreenEffect effect, float t) {
		if (t < 0) return 0;
		float attack = effect.attack();
		float hold = effect.hold();
		float release = effect.release();
		if (t < attack) return smooth(t / attack);
		if (t < attack + hold) return 1;
		if (t < attack + hold + release) return smooth(1 - (t - attack - hold) / release);
		return -1;
	}

	/** Moves a sustained effect's level toward 1 while its state holds and toward 0 after, over attack/release. */
	public static float sustained(DynamicScreenEffect effect, float level, boolean active, float seconds) {
		if (active) {
			return effect.attack() <= 0 ? 1 : Math.min(1, level + seconds / effect.attack());
		}
		return effect.release() <= 0 ? 0 : Math.max(0, level - seconds / effect.release());
	}

	/** Pulse multiplier at {@code time} seconds: 1 at the crest, {@code 1 - depth} at the trough. */
	public static float pulse(DynamicScreenEffect effect, double time) {
		if (effect.pulseHz() <= 0 || effect.pulseDepth() <= 0) return 1;
		double wave = 0.5 - 0.5 * Math.cos(2 * Math.PI * effect.pulseHz() * time);
		return (float) (1 - effect.pulseDepth() * wave);
	}

	public static float smooth(float x) {
		x = Math.max(0, Math.min(1, x));
		return x * x * (3 - 2 * x);
	}

	/** Smooth pseudo-random wobble in -1..1 for shake: three incommensurate sines with seeded phases. */
	public static float noise(double time, float frequency, long seed, int axis) {
		long mixed = seed * 0x9E3779B97F4A7C15L + axis * 0xBF58476D1CE4E5B9L;
		double p1 = ((mixed >>> 11) & 0xFFFF) / 65536.0 * Math.PI * 2;
		double p2 = ((mixed >>> 27) & 0xFFFF) / 65536.0 * Math.PI * 2;
		double p3 = ((mixed >>> 43) & 0xFFFF) / 65536.0 * Math.PI * 2;
		double w = 2 * Math.PI * frequency * time;
		return (float) (0.5 * Math.sin(w + p1) + 0.3 * Math.sin(w * 1.73 + p2) + 0.2 * Math.sin(w * 2.91 + p3));
	}

	/**
	 * Combines the running layers at {@code time}. {@code motionScale} is the player's Distortion Effects setting
	 * (shake, roll, distortion, aberration, blur), {@code fovEffectScale} their FOV Effects setting.
	 */
	public static Frame mix(List<Layer> layers, double time, float motionScale, float fovEffectScale) {
		if (layers.isEmpty()) return Frame.NEUTRAL;
		float pitch = 0, yaw = 0, roll = 0, rollShake = 0, fov = 1;
		float blur = 0, distortion = 0, distortionSpeed = 1, saturation = 1, contrast = 1, brightness = 0, aberration = 0;
		List<Integer> tints = new ArrayList<>(2);
		List<Vignette> vignettes = new ArrayList<>(2);
		List<Overlay> overlays = new ArrayList<>(2);
		List<Fog> fogs = new ArrayList<>(1);
		for (Layer layer : layers) {
			DynamicScreenEffect effect = layer.effect();
			float w = Math.max(0, Math.min(1, layer.weight() * pulse(effect, time)));
			if (w <= 0.0005F) continue;
			if (effect.shake() > 0) {
				float amount = effect.shake() * w;
				pitch += amount * SHAKE_PITCH_DEGREES * noise(time, effect.shakeFrequency(), layer.seed(), 0);
				yaw += amount * SHAKE_YAW_DEGREES * noise(time, effect.shakeFrequency(), layer.seed(), 1);
				rollShake += amount * SHAKE_ROLL_DEGREES * noise(time, effect.shakeFrequency(), layer.seed(), 2);
			}
			if (effect.fov() != 1) fov *= 1 + (effect.fov() - 1) * w;
			roll += effect.roll() * w;
			int tintAlpha = Math.round((effect.tint() >>> 24) * w);
			if (tintAlpha > 0) tints.add(tintAlpha << 24 | effect.tint() & 0xFFFFFF);
			if (effect.vignette() > 0) vignettes.add(new Vignette(effect.vignetteColor(), effect.vignette() * w));
			if (effect.overlay() != null && effect.overlayAlpha() > 0) {
				overlays.add(new Overlay(layer.content(), effect.overlay(), effect.overlayAlpha() * w));
			}
			blur = Math.max(blur, effect.blur() * w);
			if (effect.distortion() * w > distortion) {
				distortion = effect.distortion() * w;
				distortionSpeed = effect.distortionSpeed();
			}
			saturation *= 1 + (effect.saturation() - 1) * w;
			contrast *= 1 + (effect.contrast() - 1) * w;
			brightness += effect.brightness() * w;
			aberration = Math.max(aberration, effect.aberration() * w);
			if (effect.hasFog()) fogs.add(new Fog(effect.fogColor(), effect.fogStart(), effect.fogEnd(), w));
		}
		float motion = Math.max(0, Math.min(1, motionScale));
		float maxShake = Math.max(SHAKE_PITCH_DEGREES, SHAKE_YAW_DEGREES);
		pitch = clamp(pitch, maxShake) * motion;
		yaw = clamp(yaw, maxShake) * motion;
		roll = (clamp(roll, DynamicScreenEffect.MAX_ROLL) + clamp(rollShake, SHAKE_ROLL_DEGREES)) * motion;
		float fovEffect = Math.max(0, Math.min(1, fovEffectScale));
		fov = 1 + (Math.max(DynamicScreenEffect.MIN_FOV, Math.min(DynamicScreenEffect.MAX_FOV, fov)) - 1) * fovEffect;
		return new Frame(pitch, yaw, roll, fov, tints, vignettes, overlays,
				Math.min(DynamicScreenEffect.MAX_BLUR, blur) * motion, Math.min(1, distortion) * motion, distortionSpeed,
				Math.max(0, Math.min(2, saturation)), Math.max(0.5F, Math.min(2, contrast)),
				Math.max(-0.5F, Math.min(0.5F, brightness)), Math.min(1, aberration) * motion, fogs);
	}

	private static float clamp(float value, float limit) {
		return Math.max(-limit, Math.min(limit, value));
	}

	/** True for a played effect that would strobe: a strong tint arriving within 0.15 s. */
	public static boolean isFlash(DynamicScreenEffect effect) {
		return (effect.tint() >>> 24) >= 77 && effect.attack() <= 0.15F;
	}

	/** Counts strong flashes in a sliding second; past the limit the next ones are dimmed. Not thread-safe. */
	public static final class FlashLimiter {
		private final double[] recent = new double[MAX_FLASHES_PER_SECOND];
		private int next;

		/** The intensity multiplier for a flash starting at {@code time} seconds. */
		public float admit(double time) {
			double oldest = recent[next];
			if (oldest != 0 && time - oldest < 1.0) return LIMITED_FLASH_SCALE;
			recent[next] = time == 0 ? 1e-9 : time;
			next = (next + 1) % recent.length;
			return 1;
		}
	}

	/**
	 * Fog end after blending {@code layer} over a vanilla fog that ends at {@code vanillaEnd}: effect fog only ever
	 * brings fog nearer, by the layer weight.
	 */
	public static float fogEnd(float vanillaEnd, Fog layer) {
		float target = Math.min(vanillaEnd, layer.end());
		return vanillaEnd + (target - vanillaEnd) * layer.weight();
	}

	public static float fogStart(float vanillaStart, float blendedEnd, Fog layer) {
		float target = Math.min(layer.start(), blendedEnd);
		return Math.min(blendedEnd, vanillaStart + (target - vanillaStart) * layer.weight());
	}

	public static int blendRgb(int from, int to, float weight) {
		float w = Math.max(0, Math.min(1, weight));
		int r = Math.round(((from >> 16) & 255) + (((to >> 16) & 255) - ((from >> 16) & 255)) * w);
		int g = Math.round(((from >> 8) & 255) + (((to >> 8) & 255) - ((from >> 8) & 255)) * w);
		int b = Math.round((from & 255) + ((to & 255) - (from & 255)) * w);
		return r << 16 | g << 8 | b;
	}
}
