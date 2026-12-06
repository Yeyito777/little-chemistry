package com.yeyito.littlechemistry.client;

import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Client mods that already move items with mouse drags or the wheel. When one is installed, our version of that
 * tweak stands down: running both makes every drag or wheel step act twice (e.g. two items per slot on a right-drag).
 */
final class OtherMouseMods {
	/** Right-drag one-each, left-drag gather and shift-drag move. */
	static final List<String> DRAG_MOD_IDS = List.of("mousetweaks", "itemscroller");
	/** Wheel over a stack moves single items. */
	static final List<String> WHEEL_MOD_IDS = List.of("mousetweaks", "mousewheelie", "itemscroller");

	private OtherMouseMods() {
	}

	/** The first installed mod that does its own drag tweaks, if any. */
	static Optional<String> dragOwner(Predicate<String> isLoaded) {
		return DRAG_MOD_IDS.stream().filter(isLoaded).findFirst();
	}

	/** The first installed mod that does its own wheel item moving, if any. */
	static Optional<String> wheelOwner(Predicate<String> isLoaded) {
		return WHEEL_MOD_IDS.stream().filter(isLoaded).findFirst();
	}
}
