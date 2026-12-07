package com.yeyito.littlechemistry.transport;

import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import net.minecraft.core.Direction;

/**
 * A port's faces in model space: FRONT is the model's north face (the side a directional block faces), BACK south,
 * LEFT west (x = 0), RIGHT east (x = 16). They turn with a directional block.
 */
public enum DynamicPortSide {
	FRONT,
	BACK,
	LEFT,
	RIGHT,
	UP,
	DOWN,
	/** The four horizontal faces. */
	SIDES,
	/** Every face. */
	ALL;

	/** Whether this side covers the given model-local direction. */
	public boolean coversLocal(Direction local) {
		return switch (this) {
			case FRONT -> local == Direction.NORTH;
			case BACK -> local == Direction.SOUTH;
			case LEFT -> local == Direction.WEST;
			case RIGHT -> local == Direction.EAST;
			case UP -> local == Direction.UP;
			case DOWN -> local == Direction.DOWN;
			case SIDES -> local.getAxis().isHorizontal();
			case ALL -> true;
		};
	}

	/** Whether this side covers a world direction for a block whose model north faces {@code facing}. */
	public boolean covers(Direction world, Direction facing) {
		return coversLocal(toLocal(world, facing));
	}

	/** The model-local direction of a world direction for a model whose north faces {@code facing}. */
	public static Direction toLocal(Direction world, Direction facing) {
		if (world.getAxis().isVertical()) return world;
		for (Direction local : Direction.Plane.HORIZONTAL) {
			if (DynamicCarrierBlock.orientFromNorth(local, facing) == world) return local;
		}
		return world;
	}
}
