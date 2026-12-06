package com.yeyito.littlechemistry.client;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OtherMouseModsTest {
	@Test
	void mouseTweaksOwnsDragsAndWheel() {
		Set<String> loaded = Set.of("fabric-api", "mousetweaks", "little_chemistry");
		assertEquals(Optional.of("mousetweaks"), OtherMouseMods.dragOwner(loaded::contains));
		assertEquals(Optional.of("mousetweaks"), OtherMouseMods.wheelOwner(loaded::contains));
	}

	@Test
	void mouseWheelieOwnsOnlyTheWheel() {
		Set<String> loaded = Set.of("fabric-api", "mousewheelie", "little_chemistry");
		assertEquals(Optional.empty(), OtherMouseMods.dragOwner(loaded::contains));
		assertEquals(Optional.of("mousewheelie"), OtherMouseMods.wheelOwner(loaded::contains));
	}

	@Test
	void itemScrollerOwnsDragsAndWheel() {
		Set<String> loaded = Set.of("itemscroller", "malilib");
		assertEquals(Optional.of("itemscroller"), OtherMouseMods.dragOwner(loaded::contains));
		assertEquals(Optional.of("itemscroller"), OtherMouseMods.wheelOwner(loaded::contains));
	}

	@Test
	void ourTweaksRunWithOnlyFabricApi() {
		Set<String> loaded = Set.of("fabric-api", "little_chemistry", "minecraft", "jade", "litematica");
		assertEquals(Optional.empty(), OtherMouseMods.dragOwner(loaded::contains));
		assertEquals(Optional.empty(), OtherMouseMods.wheelOwner(loaded::contains));
	}
}
