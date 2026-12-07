package com.yeyito.littlechemistry.transport;

/**
 * One tick of charge flow through a network, as pure arithmetic over each endpoint's offer and room. Generators (OUT)
 * feed consumers (IN) first, their surplus charges storage (BOTH), and storage covers what generators cannot. Nothing
 * flows between two storage blocks, so batteries never slosh. Total flow is capped by the network's throughput;
 * shares are proportional, remainders to the earliest endpoints, so results are deterministic.
 */
public final class EnergyBalancer {
	private EnergyBalancer() {
	}

	/**
	 * @param modes     each endpoint's port mode
	 * @param offer     charge each endpoint can give this tick (stored, bounded by maxOutput); ignored for IN
	 * @param room      charge each endpoint can take this tick (free space, bounded by maxInput); ignored for OUT
	 * @param throughput the network's per-tick limit
	 * @return the signed change for each endpoint (negative = gave)
	 */
	public static long[] balance(DynamicPortMode[] modes, long[] offer, long[] room, long throughput) {
		int count = modes.length;
		long[] delta = new long[count];
		long generation = 0;
		long storedOffer = 0;
		long demand = 0;
		long storageRoom = 0;
		for (int index = 0; index < count; index++) {
			switch (modes[index]) {
				case OUT -> generation += Math.max(0, offer[index]);
				case IN -> demand += Math.max(0, room[index]);
				case BOTH -> {
					storedOffer += Math.max(0, offer[index]);
					storageRoom += Math.max(0, room[index]);
				}
			}
		}
		long toConsumers = Math.min(demand, Math.min(generation + storedOffer, throughput));
		long fromGenerators = Math.min(generation, toConsumers);
		long fromStorage = toConsumers - fromGenerators;
		long toStorage = Math.min(generation - fromGenerators, Math.min(storageRoom, throughput - toConsumers));
		distribute(modes, DynamicPortMode.OUT, offer, generation, fromGenerators + toStorage, -1, delta);
		distribute(modes, DynamicPortMode.IN, room, demand, toConsumers, 1, delta);
		if (fromStorage > 0) distribute(modes, DynamicPortMode.BOTH, offer, storedOffer, fromStorage, -1, delta);
		if (toStorage > 0) distribute(modes, DynamicPortMode.BOTH, room, storageRoom, toStorage, 1, delta);
		return delta;
	}

	private static void distribute(DynamicPortMode[] modes, DynamicPortMode mode, long[] weights, long total,
			long amount, int sign, long[] delta) {
		if (amount <= 0 || total <= 0) return;
		long[] shares = new long[modes.length];
		long given = 0;
		for (int index = 0; index < modes.length; index++) {
			if (modes[index] != mode || weights[index] <= 0) continue;
			shares[index] = Math.min(weights[index], (long) ((double) amount * weights[index] / total));
			given += shares[index];
		}
		long rest = amount - given;
		for (int index = 0; index < modes.length && rest > 0; index++) {
			if (modes[index] != mode || weights[index] <= 0) continue;
			long extra = Math.min(rest, weights[index] - shares[index]);
			shares[index] += extra;
			rest -= extra;
		}
		for (int index = 0; index < modes.length; index++) delta[index] += sign * shares[index];
	}
}
