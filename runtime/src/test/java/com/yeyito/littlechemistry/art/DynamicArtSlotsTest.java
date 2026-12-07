package com.yeyito.littlechemistry.art;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DynamicArtSlotsTest {
	@Test
	void neverUsedSlotsFirstThenReleasedOldestFirst() {
		assertEquals(List.of(0, 2), DynamicArtSlots.choose(Set.of(1), DynamicArtSlots.Pool.PATTERN, List.of(), 2));
		// Everything but 5 and 9 is taken; 9 was released before 5.
		Set<Integer> taken = new java.util.HashSet<>();
		for (int slot = 0; slot < DynamicBannerPatternSpec.SLOTS; slot++) if (slot != 5 && slot != 9) taken.add(slot);
		assertEquals(List.of(9, 5), DynamicArtSlots.choose(taken, DynamicArtSlots.Pool.PATTERN, List.of(9, 5), 2));
		assertNull(DynamicArtSlots.choose(taken, DynamicArtSlots.Pool.PATTERN, List.of(9, 5), 3));
	}

	@Test
	void releaseOrderPersists(@TempDir Path directory) throws Exception {
		Path file = directory.resolve(DynamicArtSlots.Pool.PAINTING.file());
		DynamicArtSlots.writeReleased(file, List.of(4, 2));
		assertEquals(List.of(4, 2), DynamicArtSlots.readReleased(file, DynamicArtSlots.Pool.PAINTING));
	}
}
