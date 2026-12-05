package com.yeyito.littlechemistry.screenfx;

/**
 * One named camera/screen effect preset: any mix of layers, all scaled together by a timed envelope. Start from
 * {@link #of(String)} and chain {@code with...}/layer methods; every value outside its range is rejected with the range.
 * Neutral values (the defaults) switch a layer off.
 *
 * <p>Envelope: {@code attack} seconds fading in, {@code hold} seconds at full strength (played effects only), then
 * {@code release} seconds fading out. Sustained triggers fade in while their state holds and out when it ends.
 * {@code pulse(hz, depth)} breathes the whole effect (0..3 Hz). Players' accessibility settings scale motion and
 * distortion (Distortion Effects) and FOV (FOV Effects); flashes are capped and rate-limited.</p>
 */
public record DynamicScreenEffect(
		String id,
		DynamicFxTrigger trigger,
		float attack,
		float hold,
		float release,
		float shake,
		float shakeFrequency,
		float fov,
		float roll,
		int tint,
		int vignetteColor,
		float vignette,
		String overlay,
		float overlayAlpha,
		float blur,
		float distortion,
		float distortionSpeed,
		float saturation,
		float contrast,
		float brightness,
		float aberration,
		int fogColor,
		float fogStart,
		float fogEnd,
		float pulseHz,
		float pulseDepth
) {
	public static final String ID_PATTERN = "[a-z][a-z0-9_]{0,31}";
	public static final float MAX_TINT_ALPHA = 0.85F;
	public static final float MAX_ATTACK = 10.0F;
	public static final float MAX_HOLD = 60.0F;
	public static final float MAX_RELEASE = 10.0F;
	public static final float MAX_SHAKE_FREQUENCY = 25.0F;
	public static final float MIN_FOV = 0.5F;
	public static final float MAX_FOV = 1.6F;
	public static final float MAX_ROLL = 25.0F;
	public static final float MAX_BLUR = 10.0F;
	public static final float MAX_PULSE_HZ = 3.0F;
	public static final float MAX_FOG_DISTANCE = 512.0F;

	public DynamicScreenEffect {
		if (id == null || !id.matches(ID_PATTERN)) {
			throw new IllegalArgumentException("Screen effect id must match " + ID_PATTERN + ": " + id);
		}
		if (trigger == null) trigger = DynamicFxTrigger.PLAYED;
		range(id, "attack", attack, 0, MAX_ATTACK);
		range(id, "hold", hold, 0, MAX_HOLD);
		range(id, "release", release, 0, MAX_RELEASE);
		if (!trigger.sustained() && attack + hold + release <= 0.0F) {
			throw new IllegalArgumentException("Screen effect '" + id + "' lasts no time: give it hold or release seconds");
		}
		range(id, "shake", shake, 0, 1);
		range(id, "shakeFrequency", shakeFrequency, 0.5F, MAX_SHAKE_FREQUENCY);
		range(id, "fov", fov, MIN_FOV, MAX_FOV);
		range(id, "roll", roll, -MAX_ROLL, MAX_ROLL);
		if ((tint >>> 24) / 255.0F > MAX_TINT_ALPHA + 0.002F) {
			throw new IllegalArgumentException("Screen effect '" + id + "' tint/flash alpha is capped at "
					+ MAX_TINT_ALPHA + " (0xD9) so the screen never goes fully opaque");
		}
		rgb(id, "vignetteColor", vignetteColor);
		range(id, "vignette", vignette, 0, 1);
		if (overlay != null && !overlay.matches(ID_PATTERN)) {
			throw new IllegalArgumentException("Screen effect '" + id + "' overlay id must match " + ID_PATTERN);
		}
		range(id, "overlayAlpha", overlayAlpha, 0, 1);
		if (overlay == null && overlayAlpha != 0) overlayAlpha = 0;
		range(id, "blur", blur, 0, MAX_BLUR);
		range(id, "distortion", distortion, 0, 1);
		range(id, "distortionSpeed", distortionSpeed, 0.05F, 4);
		range(id, "saturation", saturation, 0, 2);
		range(id, "contrast", contrast, 0.5F, 2);
		range(id, "brightness", brightness, -0.5F, 0.5F);
		range(id, "aberration", aberration, 0, 1);
		rgb(id, "fogColor", fogColor);
		if (fogEnd != 0 || fogStart != 0) {
			range(id, "fogEnd", fogEnd, 1, MAX_FOG_DISTANCE);
			range(id, "fogStart", fogStart, -8, fogEnd);
		}
		range(id, "pulseHz", pulseHz, 0, MAX_PULSE_HZ);
		range(id, "pulseDepth", pulseDepth, 0, 1);
	}

	/** A played effect that fades in over 0.1 s, holds 0.5 s and fades out over 0.5 s; add layers to it. */
	public static DynamicScreenEffect of(String id) {
		return new DynamicScreenEffect(id, DynamicFxTrigger.PLAYED, 0.1F, 0.5F, 0.5F, 0, 12, 1, 0, 0, 0, 0, null, 0, 0,
				0, 1, 1, 1, 0, 0, 0, 0, 0, 0, 0);
	}

	/** True when at least one layer differs from neutral. */
	public boolean hasVisibleLayer() {
		return shake > 0 || fov != 1 || roll != 0 || (tint >>> 24) != 0 || vignette > 0 || overlay != null || blur > 0
				|| distortion > 0 || saturation != 1 || contrast != 1 || brightness != 0 || aberration > 0 || fogEnd > 0;
	}

	private static void range(String id, String name, float value, float min, float max) {
		if (!Float.isFinite(value) || value < min || value > max) {
			throw new IllegalArgumentException("Screen effect '" + id + "' " + name + " must be within " + min + ".."
					+ max + ", not " + value);
		}
	}

	private static void rgb(String id, String name, int value) {
		if ((value & 0xFF000000) != 0) {
			throw new IllegalArgumentException("Screen effect '" + id + "' " + name + " is RGB (0xRRGGBB) without alpha");
		}
	}

	private DynamicScreenEffect copy(DynamicFxTrigger trigger, float attack, float hold, float release, float shake,
			float shakeFrequency, float fov, float roll, int tint, int vignetteColor, float vignette, String overlay,
			float overlayAlpha, float blur, float distortion, float distortionSpeed, float saturation, float contrast,
			float brightness, float aberration, int fogColor, float fogStart, float fogEnd, float pulseHz,
			float pulseDepth) {
		return new DynamicScreenEffect(id, trigger, attack, hold, release, shake, shakeFrequency, fov, roll, tint,
				vignetteColor, vignette, overlay, overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast,
				brightness, aberration, fogColor, fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** Fade in, hold at full strength (played effects), fade out; seconds. */
	public DynamicScreenEffect envelope(float attack, float hold, float release) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, fov, roll, tint, vignetteColor, vignette,
				overlay, overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast, brightness, aberration,
				fogColor, fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** Runs while a state holds instead of when played (see {@link DynamicFxTrigger}). */
	public DynamicScreenEffect whileState(DynamicFxTrigger value) {
		return copy(value, attack, hold, release, shake, shakeFrequency, fov, roll, tint, vignetteColor, vignette,
				overlay, overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast, brightness, aberration,
				fogColor, fogStart, fogEnd, pulseHz, pulseDepth);
	}

	public DynamicScreenEffect whileHeld() { return whileState(DynamicFxTrigger.of(DynamicFxTrigger.Kind.HELD)); }
	public DynamicScreenEffect whileInMainHand() { return whileState(DynamicFxTrigger.of(DynamicFxTrigger.Kind.MAIN_HAND)); }
	public DynamicScreenEffect whileWorn() { return whileState(DynamicFxTrigger.of(DynamicFxTrigger.Kind.WORN)); }
	public DynamicScreenEffect whileUsing() { return whileState(DynamicFxTrigger.of(DynamicFxTrigger.Kind.USING)); }
	public DynamicScreenEffect whileInFluid() { return whileState(DynamicFxTrigger.of(DynamicFxTrigger.Kind.IN_FLUID)); }
	/** While the viewer has a mob effect, e.g. {@code "minecraft:nausea"}. */
	public DynamicScreenEffect whileEffect(String mobEffectId) { return whileState(DynamicFxTrigger.effect(mobEffectId)); }

	/** Camera shake: strength 0..1 (1 is a violent quake), frequency 0.5..25 Hz. */
	public DynamicScreenEffect shake(float strength, float frequency) {
		return copy(trigger, attack, hold, release, strength, frequency, fov, roll, tint, vignetteColor, vignette,
				overlay, overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast, brightness, aberration,
				fogColor, fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** Field-of-view multiplier 0.5..1.6: below 1 zooms in (scopes, focus), above 1 widens (speed, blast). */
	public DynamicScreenEffect fov(float multiplier) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, multiplier, roll, tint, vignetteColor,
				vignette, overlay, overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast, brightness,
				aberration, fogColor, fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** Camera roll in degrees, -25..25 (positive tilts clockwise). */
	public DynamicScreenEffect roll(float degrees) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, fov, degrees, tint, vignetteColor, vignette,
				overlay, overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast, brightness, aberration,
				fogColor, fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** Full-screen colour wash, ARGB (alpha at most 0xD9 = 0.85). A short bright tint with a fast attack is a flash. */
	public DynamicScreenEffect tint(int argb) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, fov, roll, argb, vignetteColor, vignette,
				overlay, overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast, brightness, aberration,
				fogColor, fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** A flash: tint in {@code rgb} at {@code strength} 0..0.85 (set a fast attack and short release). */
	public DynamicScreenEffect flash(int rgb, float strength) {
		int alpha = Math.round(Math.max(0, Math.min(MAX_TINT_ALPHA, strength)) * 255.0F);
		return tint(alpha << 24 | (rgb & 0xFFFFFF));
	}

	/** Darkened/coloured screen edges: RGB colour, strength 0..1. */
	public DynamicScreenEffect vignette(int rgb, float strength) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, fov, roll, tint, rgb, strength, overlay,
				overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast, brightness, aberration, fogColor,
				fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** Draws this content's overlay texture {@code overlayId} stretched over the screen at {@code alpha} 0..1. */
	public DynamicScreenEffect overlay(String overlayId, float alpha) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, fov, roll, tint, vignetteColor, vignette,
				overlayId, alpha, blur, distortion, distortionSpeed, saturation, contrast, brightness, aberration,
				fogColor, fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** Blurs the world view (not the HUD): radius 0..10 pixels. */
	public DynamicScreenEffect blur(float radius) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, fov, roll, tint, vignetteColor, vignette,
				overlay, overlayAlpha, radius, distortion, distortionSpeed, saturation, contrast, brightness, aberration,
				fogColor, fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** Heat-haze/underwater wobble of the world view: amount 0..1, speed 0.05..4. */
	public DynamicScreenEffect distortion(float amount, float speed) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, fov, roll, tint, vignetteColor, vignette,
				overlay, overlayAlpha, blur, amount, speed, saturation, contrast, brightness, aberration, fogColor,
				fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** Colour grade of the world view: saturation 0..2 (0 greyscale), contrast 0.5..2, brightness -0.5..0.5. */
	public DynamicScreenEffect grade(float saturation, float contrast, float brightness) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, fov, roll, tint, vignetteColor, vignette,
				overlay, overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast, brightness, aberration,
				fogColor, fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** Chromatic aberration (colour fringes at the edges): 0..1. */
	public DynamicScreenEffect aberration(float amount) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, fov, roll, tint, vignetteColor, vignette,
				overlay, overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast, brightness, amount,
				fogColor, fogStart, fogEnd, pulseHz, pulseDepth);
	}

	/** Fog of {@code rgb} from {@code start} to {@code end} blocks away (end 1..512; vanilla fog stays if nearer). */
	public DynamicScreenEffect fog(int rgb, float start, float end) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, fov, roll, tint, vignetteColor, vignette,
				overlay, overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast, brightness, aberration,
				rgb, start, end, pulseHz, pulseDepth);
	}

	/** Breathes the whole effect: {@code hz} 0..3, {@code depth} 0..1 (how far it dips). */
	public DynamicScreenEffect pulse(float hz, float depth) {
		return copy(trigger, attack, hold, release, shake, shakeFrequency, fov, roll, tint, vignetteColor, vignette,
				overlay, overlayAlpha, blur, distortion, distortionSpeed, saturation, contrast, brightness, aberration,
				fogColor, fogStart, fogEnd, hz, depth);
	}

	/** Played duration in seconds (attack + hold + release); sustained effects end when their state does. */
	public float duration() {
		return attack + hold + release;
	}

	public boolean hasFog() {
		return fogEnd > 0;
	}

	/** True when it needs the world-view post shader (blur, distortion, grade, aberration). */
	public boolean needsPost() {
		return blur > 0 || distortion > 0 || saturation != 1 || contrast != 1 || brightness != 0 || aberration > 0;
	}
}
