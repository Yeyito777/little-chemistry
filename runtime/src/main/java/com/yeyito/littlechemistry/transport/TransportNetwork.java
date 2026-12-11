package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiCache;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.jspecify.annotations.Nullable;

/** One connected run of conduits of a medium with the buffers it touches. Immutable apart from cursors; rebuilt on change. */
final class TransportNetwork {
	final DynamicTransportMedium medium;
	final long[] conduits;
	final Endpoint[] endpoints;
	final long rate;
	boolean valid = true;
	int cursor;
	double itemBudget;
	/** Positions next to the network that were unloaded when it was built; it rebuilds once they load. */
	long @Nullable [] unloaded;
	/** Amount moved by the last step (charge, droplets, or items) and the game time of the last step that moved any. */
	long lastMoved;
	long lastActiveTick = Long.MIN_VALUE;

	TransportNetwork(DynamicTransportMedium medium, long[] conduits, Endpoint[] endpoints, long rate) {
		this.medium = medium;
		this.conduits = conduits;
		this.endpoints = endpoints;
		this.rate = rate;
	}

	/**
	 * A buffer the network reaches. Generated blocks with ports carry their block entity and port mode; other
	 * inventories and tanks are reached through a Fabric lookup cache, as sources when an extracting segment touches them.
	 */
	record Endpoint(BlockPos position, Direction face, DynamicPortMode mode,
			@Nullable DynamicBlockEntity generated, @Nullable BlockApiCache<? extends Storage<?>, Direction> cache,
			@Nullable BlockApiCache<HostCharge, Direction> hostCharge) {
		Endpoint(BlockPos position, Direction face, DynamicPortMode mode,
				@Nullable DynamicBlockEntity generated, @Nullable BlockApiCache<? extends Storage<?>, Direction> cache) {
			this(position, face, mode, generated, cache, null);
		}
	}
}
