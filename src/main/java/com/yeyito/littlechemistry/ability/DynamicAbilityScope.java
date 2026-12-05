package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.content.DynamicContentType;

import java.util.Locale;

/**
 * When an invention's ability is usable, or its HUD piece is shown, for a player. {@code NATURAL} resolves by the
 * content's kind: items while held, armor while worn, blocks while carried, entities while ridden.
 */
public enum DynamicAbilityScope {
	NATURAL,
	/** This content in the main hand or the off hand. */
	HELD,
	/** This armor in its equipment slot. */
	WORN,
	/** Anywhere in the player's inventory, hands, or armor. */
	CARRIED,
	/** Riding this generated entity (a mount or vehicle). */
	RIDING,
	/** Only while granted to the player by behavior ({@code Abilities.grant}), e.g. by food, an effect, or a transformation. */
	GRANTED,
	/** For every player while the content exists in the world. */
	ALWAYS;

	public DynamicAbilityScope resolve(DynamicContentType type) {
		if (this != NATURAL) return this;
		return switch (type) {
			case ITEM -> HELD;
			case ARMOR -> WORN;
			case BLOCK -> CARRIED;
			case ENTITY -> RIDING;
		};
	}

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static DynamicAbilityScope parse(String value) {
		return valueOf(value.toUpperCase(Locale.ROOT));
	}
}
