package com.yeyito.littlechemistry.crafting;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class VanillaStationTest {
	@BeforeAll
	static void bootstrapMinecraftRegistries() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void everyStationHasAUniqueStableIdAndUsableSlots() {
		Set<String> ids = new HashSet<>();
		for (VanillaStation station : VanillaStation.values()) {
			assertTrue(ids.add(station.id()));
			assertEquals(station, VanillaStation.parse(station.id()));
			assertTrue(station.minimumInputs() >= 1 && station.minimumInputs() <= station.slots().size());
			assertTrue(station.maximumOutput() >= 1 && station.maximumOutput() <= 64);
		}
		assertThrows(IllegalArgumentException.class, () -> VanillaStation.parse("toaster"));
	}

	@Test
	void emptyInputsNeverFormARecipe() {
		for (VanillaStation station : VanillaStation.values()) {
			List<ItemStack> empty = Collections.nCopies(station.slots().size(), ItemStack.EMPTY);
			assertNull(StationSignature.of(station, empty));
		}
		assertThrows(IllegalArgumentException.class,
				() -> new StationSignature(VanillaStation.ANVIL, List.of(ItemStack.EMPTY)));
	}
}
