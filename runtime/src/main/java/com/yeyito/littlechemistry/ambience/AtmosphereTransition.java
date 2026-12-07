package com.yeyito.littlechemistry.ambience;

import org.jspecify.annotations.Nullable;

/**
 * What arriving in (or leaving) a dimension feels like: the view fades in from a colour, a sound plays, a screen
 * effect runs, and the sound bed waits before fading in. Realm exits may name one of the destination's transitions.
 *
 * @param id       short id unique in the atmosphere
 * @param color    ARGB the view starts covered by (alpha 0 = no fade; 0xFF000000 = from black)
 * @param hold     seconds the colour stays fully on before fading (0-10)
 * @param fadeIn   seconds it then takes to clear (0-20)
 * @param sound    a sound played in the head as it starts (own id, {@code content/sound}, namespaced id), or null
 * @param volume   0-1
 * @param pitch    0.5-2
 * @param fx       a screen effect to play, {@code content/effect_id} (see effects.md), or null
 * @param bedDelay seconds before the bed and stingers start (0-30)
 */
public record AtmosphereTransition(String id, int color, float hold, float fadeIn, @Nullable String sound, float volume,
		float pitch, @Nullable String fx, float bedDelay) {
	public AtmosphereTransition {
		id = AmbienceText.id(id, "transition");
		hold = AmbienceText.range(hold, 0, 10, "transition " + id + " hold");
		fadeIn = AmbienceText.range(fadeIn, 0, 20, "transition " + id + " fadeIn");
		if (sound != null && sound.isBlank()) sound = null;
		if (sound != null) sound = AmbienceText.sound(sound, "transition " + id);
		volume = AmbienceText.range(volume, 0, 1, "transition " + id + " volume");
		pitch = AmbienceText.range(pitch, 0.5F, 2, "transition " + id + " pitch");
		if (fx != null && fx.isBlank()) fx = null;
		if (fx != null && !fx.matches("[a-z0-9_]{1,64}/[a-z][a-z0-9_]{0,31}")) {
			com.yeyito.littlechemistry.content.ValidationProblems.report("transition " + id
					+ " fx must be content_id/effect_id: " + fx);
		}
		bedDelay = AmbienceText.range(bedDelay, 0, 30, "transition " + id + " bedDelay");
	}

	/** The view fades in from {@code argb} over {@code seconds}. */
	public static AtmosphereTransition fadeFrom(String id, int argb, float seconds) {
		return new AtmosphereTransition(id, argb, 0, seconds, null, 1, 1, null, 0);
	}

	public AtmosphereTransition withHold(float seconds) {
		return new AtmosphereTransition(id, color, seconds, fadeIn, sound, volume, pitch, fx, bedDelay);
	}

	public AtmosphereTransition withSound(String reference, float vol, float pit) {
		return new AtmosphereTransition(id, color, hold, fadeIn, reference, vol, pit, fx, bedDelay);
	}

	/** Also plays screen effect {@code content/effect}. */
	public AtmosphereTransition withFx(String contentAndEffect) {
		return new AtmosphereTransition(id, color, hold, fadeIn, sound, volume, pitch, contentAndEffect, bedDelay);
	}

	public AtmosphereTransition withBedDelay(float seconds) {
		return new AtmosphereTransition(id, color, hold, fadeIn, sound, volume, pitch, fx, seconds);
	}

	public float duration() {
		return hold + fadeIn;
	}

	public String describe() {
		StringBuilder text = new StringBuilder(id).append(": ");
		if ((color >>> 24) > 0) {
			text.append(String.format(java.util.Locale.ROOT, "from #%08x hold %ss fade %ss", color,
					AmbienceText.fmt(hold), AmbienceText.fmt(fadeIn)));
		} else {
			text.append("no fade");
		}
		if (sound != null) text.append(", sound ").append(sound);
		if (fx != null) text.append(", fx ").append(fx);
		if (bedDelay > 0) text.append(", bed after ").append(AmbienceText.fmt(bedDelay)).append(" s");
		return text.toString();
	}
}
