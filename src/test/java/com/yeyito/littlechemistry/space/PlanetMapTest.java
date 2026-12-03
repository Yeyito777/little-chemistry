package com.yeyito.littlechemistry.space;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PlanetMapTest {
	private static PlanetMapData sampleMap() {
		int width = 64;
		int height = 32;
		byte[] indices = new byte[width * height];
		for (int i = 0; i < indices.length; i++) indices[i] = (byte) ((i / 7) % 3);
		return new PlanetMapData(width, height, new int[] {0x1B3A6E, 0x7AAE4A, 0xD9C78C}, indices);
	}

	@Test
	void mapSurvivesEncoding() throws IOException {
		PlanetMapData map = sampleMap();
		byte[] encoded = map.encode();
		assertTrue(encoded.length < PlanetMapData.MAX_ENCODED_BYTES);
		PlanetMapData decoded = PlanetMapData.decode(encoded);
		assertEquals(map.width(), decoded.width());
		assertEquals(map.height(), decoded.height());
		assertArrayEquals(map.palette(), decoded.palette());
		assertArrayEquals(map.indices(), decoded.indices());
	}

	@Test
	void corruptMapsAreRejected() {
		byte[] encoded = sampleMap().encode();
		assertThrows(IOException.class, () -> PlanetMapData.decode(Arrays.copyOf(encoded, encoded.length / 2)));
		assertThrows(IllegalArgumentException.class,
				() -> new PlanetMapData(2, 1, new int[] {0}, new byte[] {0, 3}));
	}

	@Test
	void bakedTextureHasSurfaceAndClouds() {
		int[] pixels = PlanetBake.bake(sampleMap(), 7);
		assertEquals(PlanetBake.WIDTH * PlanetBake.HALF * 2, pixels.length);
		int[] generic = PlanetBake.bake(null, 7);
		assertEquals(pixels.length, generic.length);
		assertArrayEquals(generic, PlanetBake.bake(null, 7), "baking is deterministic");
	}

	@Test
	void oceansAreWaterAndIceIsNot() {
		int ocean = PlanetPalette.color("ocean", true, false, 0.5F, 0x3F76E4);
		int deep = PlanetPalette.color("deep_lukewarm_ocean", true, false, 0.5F, 0x45ADF2);
		int frozen = PlanetPalette.color("frozen_ocean", true, false, 0.0F, 0x3938C9);
		assertTrue(PlanetBake.isWater(ocean));
		assertTrue(PlanetBake.isWater(deep));
		assertFalse(PlanetBake.isWater(frozen));
		assertFalse(PlanetBake.isWater(PlanetPalette.color("plains", false, false, 0.8F, 0x3F76E4)));
		assertFalse(PlanetBake.isWater(PlanetPalette.color("desert", false, false, 2.0F, 0x3F76E4)));
	}

	@Test
	void seamBlendsFromOwnSamplesToWrappedOnes() {
		int start = PlanetMap.WIDTH - PlanetMap.SEAM;
		int wrappedAtStart = 0;
		int wrappedAtEnd = 0;
		for (int z = 0; z < PlanetMap.HEIGHT; z++) {
			if (PlanetMap.seamPicksWrapped(start, z)) wrappedAtStart++;
			if (PlanetMap.seamPicksWrapped(PlanetMap.WIDTH - 1, z)) wrappedAtEnd++;
		}
		assertEquals(0, wrappedAtStart);
		assertEquals(PlanetMap.HEIGHT, wrappedAtEnd);
	}
}
