package com.yeyito.littlechemistry.content;

import java.util.Locale;

/** When a {@link DynamicPlayerForm} is on a player. A form with several triggers is on while any of them holds. */
public enum DynamicPlayerTrigger {
	/** The content's stack is in either hand. */
	HELD,
	/** The content's stack is in the main hand. */
	MAIN_HAND,
	/** The player is using (holding right-click with) the content's stack. */
	USING,
	/** The content's armor piece is worn in its slot. */
	WORN,
	/** Granted by behavior ({@code DynamicPlayerForms.grant}) or {@code /littlechemistry form grant}; saved with the player. */
	GRANTED;

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static DynamicPlayerTrigger parse(String value) {
		for (DynamicPlayerTrigger trigger : values()) if (trigger.serializedName().equals(value)) return trigger;
		throw new IllegalArgumentException("Player form trigger must be held, main_hand, using, worn or granted, not: " + value);
	}

	/** Whether this trigger can ever hold for a definition of {@code type}. */
	public boolean appliesTo(DynamicContentType type) {
		return switch (this) {
			case GRANTED -> true;
			case HELD, MAIN_HAND -> type == DynamicContentType.ITEM || type == DynamicContentType.BLOCK;
			case USING -> type == DynamicContentType.ITEM;
			case WORN -> type == DynamicContentType.ARMOR;
		};
	}
}
