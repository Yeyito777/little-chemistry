package com.yeyito.littlechemistry.transport;

import org.junit.jupiter.api.Test;

import static com.yeyito.littlechemistry.transport.DynamicPortMode.BOTH;
import static com.yeyito.littlechemistry.transport.DynamicPortMode.IN;
import static com.yeyito.littlechemistry.transport.DynamicPortMode.OUT;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class EnergyBalancerTest {
	@Test
	void generatorFeedsConsumersThenChargesBattery() {
		long[] delta = EnergyBalancer.balance(new DynamicPortMode[] {OUT, IN, BOTH},
				new long[] {40, 0, 0}, new long[] {0, 10, 1000}, 1000);
		assertArrayEquals(new long[] {-40, 10, 30}, delta);
	}

	@Test
	void batteryCoversWhatGeneratorsCannot() {
		long[] delta = EnergyBalancer.balance(new DynamicPortMode[] {OUT, IN, BOTH},
				new long[] {5, 0, 100}, new long[] {0, 20, 50}, 1000);
		assertArrayEquals(new long[] {-5, 20, -15}, delta);
	}

	@Test
	void batteriesNeverSloshIntoEachOther() {
		long[] delta = EnergyBalancer.balance(new DynamicPortMode[] {BOTH, BOTH},
				new long[] {100, 0}, new long[] {0, 100}, 1000);
		assertArrayEquals(new long[] {0, 0}, delta);
	}

	@Test
	void throughputCapsFlowAndSharesAreProportionalAndConserved() {
		long[] delta = EnergyBalancer.balance(new DynamicPortMode[] {OUT, IN, IN},
				new long[] {100, 0, 0}, new long[] {0, 30, 10}, 20);
		assertEquals(-20, delta[0]);
		assertEquals(15, delta[1]);
		assertEquals(5, delta[2]);
		long total = 0;
		for (long value : delta) total += value;
		assertEquals(0, total);
	}

	@Test
	void remaindersStayWithinRoom() {
		long[] delta = EnergyBalancer.balance(new DynamicPortMode[] {OUT, IN, IN, IN},
				new long[] {10, 0, 0, 0}, new long[] {0, 3, 3, 3}, 100);
		long total = 0;
		for (int index = 1; index < 4; index++) {
			total += delta[index];
			assertEquals(true, delta[index] <= 3);
		}
		assertEquals(9, total);
		assertEquals(-9, delta[0]);
	}
}
