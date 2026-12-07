package com.yeyito.littlechemistry.content;

import net.minecraft.core.Direction;

import java.util.Locale;

/**
 * Cube faces named from the model's own point of view (front is -Z, top is -Y, left is +X like vanilla's left_arm).
 * Vanilla names its polygons in Y-down model space, where the visual top is {@link Direction#DOWN}.
 */
public enum DynamicRigFace {
	TOP(Direction.DOWN),
	BOTTOM(Direction.UP),
	RIGHT(Direction.WEST),
	FRONT(Direction.NORTH),
	LEFT(Direction.EAST),
	BACK(Direction.SOUTH);

	private final Direction vanilla;

	DynamicRigFace(Direction vanilla) {
		this.vanilla = vanilla;
	}

	/** The direction vanilla's {@code ModelPart.Cube} uses for this polygon. */
	public Direction vanilla() {
		return vanilla;
	}

	public String serializedName() {
		return name().toLowerCase(Locale.ROOT);
	}

	public static DynamicRigFace parse(String value) {
		for (DynamicRigFace face : values()) if (face.serializedName().equals(value)) return face;
		throw new IllegalArgumentException("Unknown cube face '" + value + "'; use top, bottom, left, right, front or back");
	}

	public static DynamicRigFace fromVanilla(Direction direction) {
		for (DynamicRigFace face : values()) if (face.vanilla == direction) return face;
		throw new IllegalArgumentException(String.valueOf(direction));
	}
}
