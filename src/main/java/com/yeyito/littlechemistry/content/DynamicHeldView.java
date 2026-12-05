package com.yeyito.littlechemistry.content;

import net.minecraft.world.item.ItemDisplayContext;

import java.util.Locale;

/**
 * Where an item is drawn, as a held model's display overrides name it. Hands are authored for the right hand; the
 * left hand mirrors the right placement the way Minecraft mirrors any item model.
 */
public enum DynamicHeldView {
	FIRST_PERSON,
	THIRD_PERSON,
	GROUND,
	ITEM_FRAME,
	HEAD,
	GUI,
	SHELF;

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static DynamicHeldView parse(String value) {
		for (DynamicHeldView view : values()) if (view.serializedName().equals(value)) return view;
		throw new IllegalArgumentException("Unknown held view '" + value + "'; use first_person, third_person, ground, "
				+ "item_frame, head, gui or shelf");
	}

	/** The view a vanilla display context belongs to, or null for {@code NONE}. */
	public static DynamicHeldView of(ItemDisplayContext context) {
		return switch (context) {
			case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND -> FIRST_PERSON;
			case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> THIRD_PERSON;
			case GROUND -> GROUND;
			case FIXED -> ITEM_FRAME;
			case HEAD -> HEAD;
			case GUI -> GUI;
			case ON_SHELF -> SHELF;
			case NONE -> null;
		};
	}
}
