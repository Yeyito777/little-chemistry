package com.yeyito.littlechemistry.transport;

import net.minecraft.core.Direction;

/** One declared port: on which faces this block exchanges a medium with conduits and in which direction. */
public record DynamicTransportPort(DynamicTransportMedium medium, DynamicPortSide side, DynamicPortMode mode) {
	public DynamicTransportPort {
		if (medium == null || side == null || mode == null) {
			throw new IllegalArgumentException("Transport ports need a medium, a side, and a mode");
		}
	}

	public static DynamicTransportPort of(DynamicTransportMedium medium, DynamicPortSide side, DynamicPortMode mode) {
		return new DynamicTransportPort(medium, side, mode);
	}

	public boolean covers(Direction world, Direction facing) {
		return side.covers(world, facing);
	}
}
