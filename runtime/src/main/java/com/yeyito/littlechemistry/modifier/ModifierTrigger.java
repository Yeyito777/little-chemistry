package com.yeyito.littlechemistry.modifier;

import java.util.Locale;

/**
 * When a rule runs. "Bearer" is the entity carrying the modifier, or for an item modifier the entity holding, wearing,
 * or carrying the stack in its {@link ItemScope}; "other" is the trigger's other party.
 */
public enum ModifierTrigger {
	/** The modifier was put on its bearer (a natural spawn roll, a spell, a command) or the stack entered scope. */
	APPLIED("other: none"),
	/** Every {@code interval} ticks while carried. */
	TICK("other: the bearer's attack target, if any"),
	/** The bearer damaged something (melee, projectile it shot, any source it caused). */
	HIT("other: the victim"),
	/** The bearer took damage. */
	HURT("other: the attacker, if any"),
	/** The bearer killed something. */
	KILL("other: the victim"),
	/** The bearer died. */
	DEATH("other: the killer, if any"),
	/** Item modifiers: the stack was used (right click). */
	USE("other: none"),
	/** A timed modifier ran out (its lifetime or the duration it was applied for). */
	EXPIRED("other: none"),
	/** The modifier was taken off (stripped, cured, replaced) or the stack left scope; not when it expired. */
	REMOVED("other: none");

	private final String other;

	ModifierTrigger(String other) {
		this.other = other;
	}

	public String other() {
		return other;
	}

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static ModifierTrigger parse(String value) {
		if (value != null) {
			for (ModifierTrigger trigger : values()) if (trigger.serializedName().equals(value.strip())) return trigger;
		}
		throw new IllegalArgumentException("Unknown trigger '" + value
				+ "': use applied, tick, hit, hurt, kill, death, use, expired, or removed");
	}
}
