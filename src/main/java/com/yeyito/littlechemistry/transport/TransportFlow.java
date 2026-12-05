package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;

import java.util.ArrayList;
import java.util.List;

/** What one network moves in one step. */
final class TransportFlow {
	private TransportFlow() {
	}

	static long energy(TransportNetwork network) {
		TransportNetwork.Endpoint[] endpoints = network.endpoints;
		int count = endpoints.length;
		if (count < 2) return 0;
		DynamicPortMode[] modes = new DynamicPortMode[count];
		long[] offer = new long[count];
		long[] room = new long[count];
		DynamicBlockEntity[] blocks = new DynamicBlockEntity[count];
		int live = 0;
		for (TransportNetwork.Endpoint endpoint : endpoints) {
			DynamicBlockEntity block = endpoint.generated();
			if (block == null || block.isRemoved()) continue;
			DynamicContentDefinition definition = TransportStorages.definition(block);
			if (definition == null || definition.transport() == null || definition.transport().energy() == null) continue;
			DynamicEnergyBuffer buffer = definition.transport().energy();
			TransportBlockState state = block.transport();
			modes[live] = endpoint.mode();
			offer[live] = endpoint.mode().offers() ? Math.min(state.charge(), buffer.maxOutput()) : 0;
			room[live] = endpoint.mode().accepts() ? Math.min(buffer.capacity() - state.charge(), buffer.maxInput()) : 0;
			blocks[live++] = block;
		}
		if (live < 2) return 0;
		if (live < count) {
			modes = java.util.Arrays.copyOf(modes, live);
			offer = java.util.Arrays.copyOf(offer, live);
			room = java.util.Arrays.copyOf(room, live);
		}
		long[] delta = EnergyBalancer.balance(modes, offer, room, network.rate);
		long moved = 0;
		for (int index = 0; index < live; index++) {
			if (delta[index] > 0) moved += blocks[index].transport().addCharge(delta[index]);
			else if (delta[index] < 0) blocks[index].transport().takeCharge(-delta[index]);
		}
		return moved;
	}

	static long fluid(TransportNetwork network, int ticks) {
		long budget = network.rate * ticks * TransportUnits.DROPLETS_PER_MB;
		return route(network, budget);
	}

	static long items(TransportNetwork network, int ticks) {
		network.itemBudget = Math.min(network.itemBudget + network.rate * ticks / 20.0, 64);
		long budget = (long) network.itemBudget;
		if (budget <= 0) return 0;
		long moved = route(network, budget);
		network.itemBudget -= moved;
		if (network.itemBudget > network.rate) network.itemBudget = network.rate;
		return moved;
	}

	/** Sources feed consumers, then storage; storage feeds consumers. Returns the amount moved. */
	private static long route(TransportNetwork network, long budget) {
		List<TransportNetwork.Endpoint> sources = new ArrayList<>();
		List<TransportNetwork.Endpoint> stores = new ArrayList<>();
		List<TransportNetwork.Endpoint> sinks = new ArrayList<>();
		for (TransportNetwork.Endpoint endpoint : network.endpoints) {
			switch (endpoint.mode()) {
				case OUT -> sources.add(endpoint);
				case BOTH -> stores.add(endpoint);
				case IN -> sinks.add(endpoint);
			}
		}
		if (sources.isEmpty() && stores.isEmpty()) return 0;
		int rotation = network.cursor++;
		long moved = TransportNetworks.move(sources, sinks, budget, rotation);
		moved += TransportNetworks.move(sources, stores, budget - moved, rotation);
		moved += TransportNetworks.move(stores, sinks, budget - moved, rotation);
		return moved;
	}
}
