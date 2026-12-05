package com.yeyito.littlechemistry.screenfx;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicLightFieldTest {
	private static DynamicLightField one(double x, double y, double z, int level, int color) {
		return new DynamicLightField(new double[] {x}, new double[] {y}, new double[] {z}, new int[] {level},
				new int[] {color}, 1);
	}

	@Test
	void lightFallsOffOnePerBlockAcrossSections() {
		DynamicLightField field = one(15.5, 64.5, 15.5, 14, 0xFFFFFF);
		assertEquals(14, field.level(15, 64, 15));
		assertEquals(13, field.level(16, 64, 15));
		assertEquals(4, field.level(25, 64, 15));
		assertEquals(0, field.level(30, 64, 15));
		assertEquals(10, field.level(15, 60, 15), "reaches into the section below");
		assertEquals(0, DynamicLightField.EMPTY.level(0, 0, 0));
		assertEquals(0, field.tint(15, 64, 15), "white light never tints");
	}

	@Test
	void negativeCoordinatesWork() {
		DynamicLightField field = one(-0.5, -10.5, -100.5, 10, 0xFFFFFF);
		assertEquals(10, field.level(-1, -11, -101));
		assertEquals(9, field.level(0, -11, -101));
		assertEquals(6, field.level(-1, -11, -97));
	}

	@Test
	void tintIsWeightedByTheColouredShare() {
		DynamicLightField red = one(0.5, 0.5, 0.5, 15, 0xFF2010);
		int tint = red.tint(0, 0, 0);
		assertEquals(0xFF2010, tint & 0xFFFFFF);
		assertEquals(255, tint >>> 24);
		DynamicLightField mixed = new DynamicLightField(new double[] {0.5, 0.5}, new double[] {0.5, 0.5},
				new double[] {0.5, 0.5}, new int[] {15, 15}, new int[] {0xFF0000, 0xFFFFFF}, 2);
		assertEquals(128, mixed.tint(0, 0, 0) >>> 24, 1);
		int tinted = DynamicLightField.applyTint(0xFF808080, tint, 1);
		assertEquals(0x80, (tinted >> 16) & 255);
		assertTrue(((tinted >> 8) & 255) < 0x20);
	}

	/** Frame-cost budget: meshing asks for light at every block corner, so a query must stay cheap with many lights. */
	@Test
	void queriesStayCheapWithManySources() {
		Random random = new Random(1);
		int count = 256;
		double[] xs = new double[count], ys = new double[count], zs = new double[count];
		int[] levels = new int[count], colors = new int[count];
		for (int index = 0; index < count; index++) {
			xs[index] = random.nextDouble() * 128;
			ys[index] = 60 + random.nextDouble() * 16;
			zs[index] = random.nextDouble() * 128;
			levels[index] = 8 + random.nextInt(8);
			colors[index] = index % 3 == 0 ? 0xFF8040 : 0xFFFFFF;
		}
		long build = System.nanoTime();
		DynamicLightField field = new DynamicLightField(xs, ys, zs, levels, colors, count);
		build = System.nanoTime() - build;
		long sum = 0;
		int queries = 0;
		long started = System.nanoTime();
		for (int round = 0; round < 3; round++) {
			for (int x = 0; x < 128; x++) for (int y = 56; y < 80; y++) for (int z = 0; z < 128; z++) {
				sum += field.level(x, y, z);
				queries++;
			}
		}
		long elapsed = System.nanoTime() - started;
		double perQuery = elapsed / (double) queries;
		System.out.printf("DynamicLightField: %d sources, build %.2f ms, %.1f ns/query over %d queries (sum %d)%n",
				count, build / 1e6, perQuery, queries, sum);
		assertTrue(perQuery < 400, "light query too slow: " + perQuery + " ns");
		assertTrue(build < 50_000_000L, "field build too slow: " + build / 1e6 + " ms");
	}
}
