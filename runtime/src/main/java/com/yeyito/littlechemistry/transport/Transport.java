package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Server-side queries and controls for conduit networks, usable from any behavior (use, tick, random tick, live
 * hooks). Read-only apart from {@link #setExtracting}; the engine itself moves everything.
 */
public final class Transport {
	private Transport() {
	}

	/**
	 * A snapshot of one network. {@code sources}, {@code consumers}, and {@code stores} count OUT, IN, and BOTH
	 * endpoints. {@code lastMoved} is what the latest step moved: charge per tick for energy, mB per 5 ticks for
	 * fluids, items per 10 ticks for items. {@code active} is true when something moved within the last second.
	 */
	public record NetworkInfo(DynamicTransportMedium medium, int conduits, int sources, int consumers, int stores,
			long rate, long lastMoved, boolean active) {
	}

	/** The network through the conduit at {@code position}, built now if needed; null when there is none. */
	public static @Nullable NetworkInfo network(ServerLevel level, BlockPos position, DynamicTransportMedium medium) {
		TransportNetwork network = TransportNetworks.of(level).ensure(position, medium);
		if (network == null) return null;
		int sources = 0, consumers = 0, stores = 0;
		for (TransportNetwork.Endpoint endpoint : network.endpoints) {
			switch (endpoint.mode()) {
				case OUT -> sources++;
				case IN -> consumers++;
				case BOTH -> stores++;
			}
		}
		long moved = medium == DynamicTransportMedium.FLUID ? TransportUnits.toMb(network.lastMoved) : network.lastMoved;
		boolean active = network.lastActiveTick != Long.MIN_VALUE && level.getGameTime() - network.lastActiveTick <= 20;
		return new NetworkInfo(medium, network.conduits.length, sources, consumers, stores, network.rate, moved, active);
	}

	/** Every conduit position of that network (allocates; call on change or on use, not every tick per segment). */
	public static List<BlockPos> conduits(ServerLevel level, BlockPos position, DynamicTransportMedium medium) {
		TransportNetwork network = TransportNetworks.of(level).ensure(position, medium);
		if (network == null) return List.of();
		List<BlockPos> positions = new ArrayList<>(network.conduits.length);
		for (long conduit : network.conduits) positions.add(BlockPos.of(conduit));
		return List.copyOf(positions);
	}

	/** Whether this pipe segment currently pulls from what it touches (its valve, else the definition's default). */
	public static boolean isExtracting(ServerLevel level, BlockPos position) {
		if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity generated)) return false;
		DynamicTransportSpec spec = generated.transport().spec();
		if (spec == null || spec.conduit() == null || spec.conduit().kind() != DynamicConduitKind.PIPE) return false;
		int override = generated.transport().extractOverride();
		return override >= 0 ? override == 1 : spec.conduit().extract();
	}

	/**
	 * Opens or closes this pipe segment's extract valve. An open segment drains tanks and inventories it touches
	 * (including two-way ports) into the rest of the network. Saved with the block. Returns false for a non-pipe.
	 */
	public static boolean setExtracting(ServerLevel level, BlockPos position, boolean extracting) {
		if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity generated)) return false;
		DynamicTransportSpec spec = generated.transport().spec();
		if (spec == null || spec.conduit() == null || spec.conduit().kind() != DynamicConduitKind.PIPE) return false;
		int value = extracting == spec.conduit().extract() ? -1 : extracting ? 1 : 0;
		if (value != generated.transport().extractOverride()) {
			generated.transport().setExtractOverride(value);
			TransportNetworks.of(level).invalidateAround(position);
		}
		return true;
	}

	/**
	 * A host's own transport block (a {@link HostConduit}, or a block with a {@link HostCharge}) appeared or vanished:
	 * networks around it rebuild.
	 */
	public static void blockChanged(ServerLevel level, BlockPos position) {
		TransportNetworks.of(level).invalidateAround(position);
	}

	/**
	 * Keeps the networks of conduits beside a host block alive: builds any that is missing (after a restart, or after a
	 * neighbour changed). Call every few ticks from a ticking host machine; costs a map lookup per side when built.
	 */
	public static void keepNetworks(ServerLevel level, BlockPos position, DynamicTransportMedium medium) {
		TransportNetworks.of(level).keepAround(position, medium);
	}
}
