package com.yeyito.littlechemistry.plain;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class PlainSlotsTest {
	@Test
	void neverUsedFirstThenReleasedOldestFirst() {
		assertEquals(0, PlainSlots.choose("a", List.of(), List.of()));
		assertEquals(2, PlainSlots.choose("a", List.of(), List.of(0, 1)), "freed slots wait while fresh ones remain");
	}

	@Test
	void releasedFileRoundTrips() throws Exception {
		Path dir = Files.createTempDirectory("plain-slots");
		Path file = dir.resolve(PlainSlots.FILE);
		PlainSlots.writeReleased(file, List.of(5, 3, 9));
		assertEquals(List.of(5, 3, 9), PlainSlots.readReleased(file));
		Files.writeString(file, "5\njunk\n");
		assertEquals(List.of(5), PlainSlots.readReleased(file).subList(0, 1));
		assertTrue(Set.copyOf(PlainSlots.readReleased(dir.resolve("missing"))).isEmpty());
	}
}
