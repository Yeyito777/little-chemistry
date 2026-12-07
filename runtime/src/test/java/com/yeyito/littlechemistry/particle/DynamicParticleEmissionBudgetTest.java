package com.yeyito.littlechemistry.particle;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DynamicParticleEmissionBudgetTest {
	@Test
	void capsPerDefinitionLiveParticlesUntilTheirLifetimeExpires() {
		DynamicParticleEmissionBudget budget = new DynamicParticleEmissionBudget();
		int perTick = DynamicParticleEmissionBudget.MAX_PARTICLES_PER_TICK_PER_DEFINITION;
		int ticksToFill = DynamicParticleEmissionBudget.MAX_LIVE_PER_DEFINITION / perTick;

		assertEquals(perTick, count(budget.reserve("embers", 10, 100, 128)));
		assertEquals(0, count(budget.reserve("embers", 10, 100, 1)));
		for (int tick = 11; tick < 10 + ticksToFill; tick++) {
			assertEquals(perTick, count(budget.reserve("embers", tick, 100, 128)));
		}
		assertEquals(0, count(budget.reserve("embers", 10 + ticksToFill, 100, 1)));
		assertEquals(perTick, count(budget.reserve("embers", 110, 100, 128)));
	}

	@Test
	void manyCopiesOfOneDefinitionCanEachEmitEveryTick() {
		DynamicParticleEmissionBudget budget = new DynamicParticleEmissionBudget();
		for (int copy = 0; copy < 24; copy++) {
			assertEquals(1, count(budget.reserve("smoke", 1, 40, 1)));
		}
	}

	@Test
	void capsCallsEvenWhenEachCallEmitsOneParticle() {
		DynamicParticleEmissionBudget budget = new DynamicParticleEmissionBudget();

		for (int index = 0; index < DynamicParticleEmissionBudget.MAX_CALLS_PER_TICK_PER_DEFINITION; index++) {
			assertEquals(1, count(budget.reserve("spark", 4, 1, 1)));
		}
		assertEquals(0, count(budget.reserve("spark", 4, 1, 1)));
		assertEquals(1, count(budget.reserve("spark", 5, 1, 1)));
	}

	@Test
	void appliesASeparateWholeLevelBudget() {
		DynamicParticleEmissionBudget budget = new DynamicParticleEmissionBudget();
		int emitted = 0;
		for (int definition = 0; definition < 16; definition++) {
			emitted += count(budget.reserve("particle_" + definition, 1, 100, 64));
		}

		assertEquals(DynamicParticleEmissionBudget.MAX_PARTICLES_PER_TICK_PER_LEVEL, emitted);
		assertEquals(0, count(budget.reserve("another", 1, 100, 1)));
	}

	@Test
	void refundReleasesLiveCapacityButRetainsAttemptRateLimits() {
		DynamicParticleEmissionBudget budget = new DynamicParticleEmissionBudget();
		int perTick = DynamicParticleEmissionBudget.MAX_PARTICLES_PER_TICK_PER_DEFINITION;
		DynamicParticleEmissionBudget.Reservation failed = budget.reserve("spark", 7, 100, perTick);
		budget.refund(failed);

		assertEquals(0, count(budget.reserve("spark", 7, 100, 1)));
		assertEquals(perTick, count(budget.reserve("spark", 8, 100, perTick)));
	}

	private static int count(DynamicParticleEmissionBudget.Reservation reservation) {
		return reservation == null ? 0 : reservation.count();
	}
}
