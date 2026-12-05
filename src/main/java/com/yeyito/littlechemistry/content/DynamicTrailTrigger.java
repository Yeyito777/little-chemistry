package com.yeyito.littlechemistry.content;

import java.util.Locale;

/** When a {@link DynamicBeamKind#TRAIL} style draws by itself, with no behavior call. */
public enum DynamicTrailTrigger {
	/** Only when behavior starts it ({@code DynamicBeams.trail}). */
	NONE,
	/**
	 * Item content: a blade sweep while a player or mob holding it swings (attacks or uses it). Entity content: while
	 * the entity swings its arm.
	 */
	SWING,
	/**
	 * While moving: an item dropped, thrown, or held by a moving holder; an entity walking or flying; armor on a moving
	 * wearer (boots trail from the feet, helmets from the head, others from the body).
	 */
	MOVING,
	/** Like MOVING, also while standing still. */
	ALWAYS;

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static DynamicTrailTrigger parse(String value) {
		for (DynamicTrailTrigger trigger : values()) if (trigger.serializedName().equals(value)) return trigger;
		throw new IllegalArgumentException("Unknown trail trigger: " + value);
	}
}
