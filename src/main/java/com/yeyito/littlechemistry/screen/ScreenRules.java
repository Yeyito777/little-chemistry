package com.yeyito.littlechemistry.screen;

import com.yeyito.littlechemistry.content.DynamicContentType;

/** Which content kinds may carry which parts of a {@link DynamicScreenSpec}. */
public final class ScreenRules {
	private ScreenRules() {
	}

	/** Validates a spec for a definition of {@code type}; an empty spec becomes null. */
	public static DynamicScreenSpec forDefinition(DynamicScreenSpec spec, DynamicContentType type) {
		if (spec == null || spec.isEmpty()) return null;
		spec.validate();
		if (spec.book() != null && type != DynamicContentType.ITEM) {
			throw new IllegalArgumentException("Only an item can be a written book");
		}
		if (!spec.displays().isEmpty() && type == DynamicContentType.ARMOR) {
			throw new IllegalArgumentException("World displays belong to placed blocks and entities, not armor");
		}
		if (spec.useScreen() != null && type == DynamicContentType.ARMOR) {
			throw new IllegalArgumentException("Armor cannot open a screen on use; open it from behavior with Screens.open");
		}
		return spec;
	}
}
