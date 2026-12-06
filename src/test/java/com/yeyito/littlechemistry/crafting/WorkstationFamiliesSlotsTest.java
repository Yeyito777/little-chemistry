package com.yeyito.littlechemistry.crafting;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WorkstationFamiliesSlotsTest {
	@Test
	void slotPairsAcceptCommasOrSpaces() {
		assertTrue(WorkstationFamilies.parseSlots("").isEmpty());
		assertTrue(WorkstationFamilies.parseSlots(null).isEmpty());
		assertEquals(Map.of("hopper", "material", "flux", "additive"),
				WorkstationFamilies.parseSlots(" hopper=material, flux=additive "));
		assertEquals(Map.of("hopper", "material", "flux", "additive"),
				WorkstationFamilies.parseSlots("hopper=material flux=additive"));
		assertThrows(IllegalArgumentException.class, () -> WorkstationFamilies.parseSlots("hopper"));
		assertThrows(IllegalArgumentException.class, () -> WorkstationFamilies.parseSlots("hopper=a=b"));
		assertThrows(IllegalArgumentException.class, () -> WorkstationFamilies.parseSlots("=material"));
	}
}
