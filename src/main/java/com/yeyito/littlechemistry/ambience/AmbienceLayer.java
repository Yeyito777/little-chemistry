package com.yeyito.littlechemistry.ambience;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

/**
 * One looping layer of a dimension's sound bed. Layers sound together; each fades in while its condition holds and out
 * when it stops holding, over {@code fade} seconds, so beds cross-fade between places, depths, darkness, or states.
 *
 * @param id        short id unique in the atmosphere
 * @param sound     the looped sound: an own sound id ({@code "hum"}, a synthesized sound of the content with
 *                  {@code "loop": true}), {@code "other_content/sound"}, or a namespaced sound event
 *                  ({@code minecraft:ambient.basalt_deltas.loop})
 * @param gain      volume 0-1 (on the player's Ambient/Environment slider)
 * @param pitch     playback rate 0.5-2
 * @param emitters  0 = inside the head (centred, no direction); 1-4 = that many copies placed around the listener at
 *                  {@code distance} blocks that pan as the player turns, for width and a sense of space
 * @param distance  2-32 blocks from the listener to each emitter
 * @param drift     degrees per second the emitters circle the listener (0-90; a slow 3-8 feels alive)
 * @param fade      seconds to fade in or out when the condition changes (0.1-30)
 * @param when      when this layer is heard ({@link AmbienceCondition#ALWAYS})
 * @param gainValue optional per-player value key ({@link Atmospheres#setValue}) that scales the gain (clamped 0-1)
 */
public record AmbienceLayer(String id, String sound, float gain, float pitch, int emitters, float distance, float drift,
		float fade, AmbienceCondition when, @Nullable String gainValue) {
	public static final int MAX_EMITTERS = 4;

	public AmbienceLayer {
		id = AmbienceText.id(id, "bed layer");
		sound = AmbienceText.sound(sound, "bed layer " + id);
		gain = AmbienceText.range(gain, 0, 1, "bed layer " + id + " gain");
		pitch = AmbienceText.range(pitch, 0.5F, 2, "bed layer " + id + " pitch");
		if (emitters < 0 || emitters > MAX_EMITTERS) ValidationProblems.report("bed layer " + id + " emitters must be 0-4");
		emitters = Math.max(0, Math.min(MAX_EMITTERS, emitters));
		distance = AmbienceText.range(distance, 2, 32, "bed layer " + id + " distance");
		drift = AmbienceText.range(drift, 0, 90, "bed layer " + id + " drift");
		fade = AmbienceText.range(fade, 0.1F, 30, "bed layer " + id + " fade");
		if (when == null) when = AmbienceCondition.ALWAYS;
		if (gainValue != null && gainValue.isBlank()) gainValue = null;
		if (gainValue != null && !gainValue.matches("[a-z0-9_.:-]{1,48}")) {
			ValidationProblems.report("bed layer " + id + " gainValue key must be 1-48 of a-z 0-9 _ . : -");
		}
	}

	/** A centred layer at {@code gain}, always on, 3 s fades. */
	public static AmbienceLayer of(String id, String sound, float gain) {
		return new AmbienceLayer(id, sound, gain, 1, 0, 8, 0, 3, AmbienceCondition.ALWAYS, null);
	}

	public AmbienceLayer withPitch(float value) {
		return new AmbienceLayer(id, sound, gain, value, emitters, distance, drift, fade, when, gainValue);
	}

	/** {@code count} (1-4) emitters around the listener at {@code blocks} distance, circling at {@code degreesPerSecond}. */
	public AmbienceLayer spread(int count, float blocks, float degreesPerSecond) {
		return new AmbienceLayer(id, sound, gain, pitch, count, blocks, degreesPerSecond, fade, when, gainValue);
	}

	public AmbienceLayer withFade(float seconds) {
		return new AmbienceLayer(id, sound, gain, pitch, emitters, distance, drift, seconds, when, gainValue);
	}

	public AmbienceLayer when(AmbienceCondition condition) {
		return new AmbienceLayer(id, sound, gain, pitch, emitters, distance, drift, fade, condition, gainValue);
	}

	/** Scales the gain by a per-player value (0-1) that behavior or a host mod sets. */
	public AmbienceLayer scaledBy(String valueKey) {
		return new AmbienceLayer(id, sound, gain, pitch, emitters, distance, drift, fade, when, valueKey);
	}
}
