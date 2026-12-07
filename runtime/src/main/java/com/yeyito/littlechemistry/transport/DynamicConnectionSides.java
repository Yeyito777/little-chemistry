package com.yeyito.littlechemistry.transport;

import net.minecraft.core.Direction;

/** Which faces of a connecting block may join a neighbour. */
public enum DynamicConnectionSides {
	/** North, east, south, west: fences, walls, panes, hedges, belts. */
	HORIZONTAL,
	/** All six faces: cables, pipes, ducts. */
	ALL,
	/** Up and down only: posts, chains, vertical pipes. */
	VERTICAL;

	public boolean allows(Direction direction) {
		return switch (this) {
			case HORIZONTAL -> direction.getAxis().isHorizontal();
			case ALL -> true;
			case VERTICAL -> direction.getAxis().isVertical();
		};
	}
}
