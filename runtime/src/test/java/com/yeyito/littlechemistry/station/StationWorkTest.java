package com.yeyito.littlechemistry.station;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StationWorkTest {
	private static final StationProfile TABLE = StationProfile.of("t:table", "Table", 0, StationWorkMode.MANUAL, 2, 1);
	private static final StationProfile BENCH = StationProfile.of("t:bench", "Bench", 1, StationWorkMode.POWERED, 4, 2)
			.withChargePerTick(5);

	@Test
	void manualWorkOnlyAdvancesWhileCranked() {
		StationWork work = new StationWork(TABLE);
		work.target(42, 1);
		int required = StationLadder.workTicks(TABLE, 1);
		assertEquals(40, required);
		assertFalse(work.mayTake());
		work.tick(StationWork.ChargeSource.NONE);
		assertEquals(StationWork.State.WAITING_FOR_WORK, work.state());
		UUID player = UUID.randomUUID();
		work.crank(player, true);
		for (int tick = 0; tick < 10; tick++) work.tick(StationWork.ChargeSource.NONE);
		assertEquals(10, work.progress());
		work.crank(player, false);
		work.tick(StationWork.ChargeSource.NONE);
		assertEquals(10, work.progress(), "releasing pauses");
		work.crank(player, true);
		for (int tick = 0; tick < 40; tick++) work.tick(StationWork.ChargeSource.NONE);
		assertTrue(work.mayTake());
		assertEquals(StationWork.State.DONE, work.state());
		work.consume();
		assertFalse(work.mayTake(), "each craft needs its own work");
	}

	@Test
	void anotherCraftResetsProgressAndOverCapNeverCompletes() {
		StationWork work = new StationWork(TABLE);
		work.crank(UUID.randomUUID(), true);
		work.target(1, 2);
		for (int tick = 0; tick < 5; tick++) work.tick(StationWork.ChargeSource.NONE);
		work.target(2, 2);
		assertEquals(0, work.progress());
		work.target(3, 3);
		assertEquals(StationWork.State.OVER_CAP, work.state());
		assertFalse(work.mayTake());
	}

	@Test
	void vanillaResultsNeedNoWork() {
		StationWork work = new StationWork(TABLE);
		work.target(7, 0);
		assertTrue(work.mayTake());
		assertEquals(StationWork.State.IDLE, work.state());
	}

	@Test
	void poweredWorkDrawsChargeAndStarves() {
		StationWork work = new StationWork(BENCH);
		work.target(9, 3);
		long[] battery = {12};
		StationWork.ChargeSource source = amount -> {
			if (battery[0] < amount) return false;
			battery[0] -= amount;
			return true;
		};
		work.tick(source);
		work.tick(source);
		assertEquals(2, work.progress());
		assertEquals(2, battery[0]);
		work.tick(source);
		assertEquals(StationWork.State.NO_POWER, work.state());
		assertEquals(2, work.progress());
		assertEquals(StationLadder.workTicks(BENCH, 3), work.required());
		assertEquals((int) Math.ceil(Math.round(40 * Math.pow(3, 1.5)) / 2.0), work.required());
	}

	@Test
	void firstCraftOfAFreshRecipeIsFree() {
		StationWork work = new StationWork(TABLE);
		work.target(5, 2);
		work.prepay(5);
		assertTrue(work.mayTake());
		work.consume();
		assertFalse(work.mayTake());
	}

	@Test
	void statusRoundTripsThroughDataSlots() {
		StationWorkStatus status = new StationWorkStatus(StationWorkMode.POWERED, StationWork.State.NO_POWER, 2, 6, 5,
				300, 1234, -1, 123_456_789, 1_000_000_000, 70_000);
		int[] wire = StationWorkStatus.encode(status);
		for (int value : wire) assertTrue(value >= 0 && value <= 0xFFFF);
		StationWorkStatus decoded = StationWorkStatus.decode(wire);
		assertNotNull(decoded);
		assertEquals(status, decoded);
		StationWorkStatus uncapped = new StationWorkStatus(StationWorkMode.MANUAL, StationWork.State.OVER_CAP, 0,
				StationProfile.UNCAPPED, 3, 0, 0, 1, 0, 0, 0);
		assertEquals(uncapped, StationWorkStatus.decode(StationWorkStatus.encode(uncapped)));
		assertEquals(null, StationWorkStatus.decode(StationWorkStatus.encode(null)));
	}
}
