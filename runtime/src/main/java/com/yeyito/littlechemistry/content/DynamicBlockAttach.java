package com.yeyito.littlechemistry.content;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.AttachFace;

/** Which face of its support a placed block may attach to: standing on a floor, on a wall, or under a ceiling. */
public enum DynamicBlockAttach {
	FLOOR("floor", AttachFace.FLOOR),
	WALL("wall", AttachFace.WALL),
	CEILING("ceiling", AttachFace.CEILING);

	private final String serializedName;
	private final AttachFace face;

	DynamicBlockAttach(String serializedName, AttachFace face) {
		this.serializedName = serializedName;
		this.face = face;
	}

	public String serializedName() {
		return serializedName;
	}

	public AttachFace face() {
		return face;
	}

	public static DynamicBlockAttach of(AttachFace face) {
		return switch (face) {
			case FLOOR -> FLOOR;
			case WALL -> WALL;
			case CEILING -> CEILING;
		};
	}

	/** The attachment that puts the support on {@code towardSupport}: below is the floor, above the ceiling. */
	public static DynamicBlockAttach toward(Direction towardSupport) {
		return towardSupport == Direction.DOWN ? FLOOR : towardSupport == Direction.UP ? CEILING : WALL;
	}

	public static DynamicBlockAttach parse(String value) {
		for (DynamicBlockAttach attach : values()) if (attach.serializedName.equals(value)) return attach;
		throw new IllegalArgumentException("Unknown block attach face: " + value + " (floor, wall, ceiling)");
	}
}
