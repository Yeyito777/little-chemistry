package com.yeyito.littlechemistry.screenfx;

import java.util.Locale;

/**
 * What starts a screen effect for the player who sees it. {@link Kind#PLAYED} effects run once when behavior calls
 * {@code DynamicScreenFx.play...}; every other kind is a state the viewing player's client checks each tick: the effect
 * fades in over its attack while the state holds and fades out over its release after it ends.
 *
 * @param kind   the state
 * @param effect for {@link Kind#EFFECT}: a registered mob effect id such as {@code minecraft:nausea}; otherwise null
 */
public record DynamicFxTrigger(Kind kind, String effect) {
	public static final DynamicFxTrigger PLAYED = new DynamicFxTrigger(Kind.PLAYED, null);

	public enum Kind {
		/** Started by {@code DynamicScreenFx.play}/{@code playAround}; runs attack, hold, release once. */
		PLAYED,
		/** This content is in the viewer's main or off hand. */
		HELD,
		/** This content is in the viewer's main hand. */
		MAIN_HAND,
		/** This content is worn in one of the viewer's armor slots. */
		WORN,
		/** The viewer's camera is inside this content's generated fluid. */
		IN_FLUID,
		/** The viewer has the mob effect {@link #effect()}. */
		EFFECT,
		/** This content is being used (bow drawn, food eaten, item held down with right click) by the viewer. */
		USING;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Kind parse(String value) {
			for (Kind kind : values()) if (kind.serializedName().equals(value)) return kind;
			throw new IllegalArgumentException("Unknown screen effect trigger '" + value + "'");
		}
	}

	public DynamicFxTrigger {
		if (kind == null) throw new IllegalArgumentException("Screen effect trigger kind is required");
		if (kind == Kind.EFFECT) {
			if (effect == null || !effect.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
				throw new IllegalArgumentException("Trigger 'effect' needs a namespaced mob effect id like minecraft:nausea");
			}
		} else if (effect != null) {
			throw new IllegalArgumentException("Only an 'effect' trigger names a mob effect");
		}
	}

	public static DynamicFxTrigger of(Kind kind) {
		return kind == Kind.PLAYED ? PLAYED : new DynamicFxTrigger(kind, null);
	}

	public static DynamicFxTrigger effect(String mobEffectId) {
		return new DynamicFxTrigger(Kind.EFFECT, mobEffectId);
	}

	public boolean sustained() {
		return kind != Kind.PLAYED;
	}

	public String serialized() {
		return kind == Kind.EFFECT ? "effect:" + effect : kind.serializedName();
	}

	public static DynamicFxTrigger parse(String value) {
		if (value.startsWith("effect:")) return effect(value.substring("effect:".length()));
		return of(Kind.parse(value));
	}
}
