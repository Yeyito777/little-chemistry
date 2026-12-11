package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.runtime.Engine;
import net.fabricmc.fabric.api.lookup.v1.block.BlockApiLookup;
import net.minecraft.core.Direction;

/**
 * A charge buffer of a host's own block (not a generated one), so it joins the engine's energy networks: cables next
 * to it move charge in or out like any generated battery or machine. Register a provider for the host's block entity
 * type on {@link #LOOKUP} ({@code LOOKUP.registerForBlockEntity((entity, side) -> entity.charge(), TYPE)}); the
 * side may be null. Networks see the buffer the next time they rebuild (placing the block next to a cable does that).
 */
public interface HostCharge {
	BlockApiLookup<HostCharge, Direction> LOOKUP = BlockApiLookup.get(Engine.id("host_charge"), HostCharge.class,
			Direction.class);

	long charge();

	long capacity();

	/** Most charge cables may put in per tick (0: none). */
	long maxInput();

	/** Most charge cables may take out per tick (0: none). */
	long maxOutput();

	/** Adds up to {@code amount}; returns what fit. */
	long add(long amount);

	/** Removes up to {@code amount}; returns what was removed. */
	long take(long amount);

	/** How this buffer joins a network: consumers take, generators give, storage both. */
	default DynamicPortMode mode() {
		if (maxInput() > 0 && maxOutput() > 0) return DynamicPortMode.BOTH;
		return maxOutput() > 0 ? DynamicPortMode.OUT : DynamicPortMode.IN;
	}
}
