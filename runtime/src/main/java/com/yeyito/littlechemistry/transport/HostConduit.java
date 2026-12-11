package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.runtime.Engine;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import org.jspecify.annotations.Nullable;

/**
 * A host's own conduit block (a hand-made cable or pipe, not a generated one): networks walk through it like a
 * generated conduit of its medium and carry at most {@code rate} per tick through it. Register it for the block on
 * {@link #LOOKUP} ({@code LOOKUP.registerForBlocks((level, pos, state, entity, context) -> CABLE, BLOCK)}). Call
 * {@link Transport#blockChanged} when it is placed or removed, and {@link Transport#keepNetworks} now and then from a
 * ticking neighbour (a generator, a machine) so the network exists after a restart; generated conduits keep their own.
 */
public record HostConduit(DynamicTransportMedium medium, long rate) {
	public static final BlockApiLookup<HostConduit, @Nullable Void> LOOKUP = BlockApiLookup.get(
			Engine.id("host_conduit"), HostConduit.class, Void.class);

	public HostConduit {
		if (medium == null) throw new IllegalArgumentException("medium is required");
		if (rate <= 0) throw new IllegalArgumentException("rate must be positive");
	}
}
