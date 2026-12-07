package com.yeyito.littlechemistry.redstone;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class RedstonePartsTest {
	@Test
	void logicOnPowers() {
		assertEquals(15, RedstoneParts.and(3, 15, 1));
		assertEquals(0, RedstoneParts.and(3, 0));
		assertEquals(0, RedstoneParts.and());
		assertEquals(15, RedstoneParts.or(0, 0, 4));
		assertEquals(0, RedstoneParts.or(0, 0));
		assertEquals(15, RedstoneParts.xor(0, 9));
		assertEquals(0, RedstoneParts.xor(2, 9));
		assertEquals(15, RedstoneParts.not(0));
		assertEquals(0, RedstoneParts.not(1));
		assertEquals(9, RedstoneParts.compare(9, 9));
		assertEquals(0, RedstoneParts.compare(8, 9));
		assertEquals(4, RedstoneParts.subtract(13, 9));
		assertEquals(0, RedstoneParts.subtract(3, 9));
	}

	@Test
	void sensorSignalScaling() {
		assertEquals(0, Sensors.signal(0, 10));
		assertEquals(1, Sensors.signal(0.01, 10));
		assertEquals(8, Sensors.signal(5, 10));
		assertEquals(15, Sensors.signal(50, 10));
	}

	@Test
	void channelNames() {
		assertEquals("gate 7", Wireless.channel("gate 7"));
		assertThrows(IllegalArgumentException.class, () -> Wireless.channel(""));
		assertThrows(IllegalArgumentException.class, () -> Wireless.channel("x".repeat(33)));
		assertThrows(IllegalArgumentException.class, () -> Wireless.channel("a\nb"));
	}
}
