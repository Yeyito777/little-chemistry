package com.yeyito.littlechemistry.content;

import com.mojang.math.OctahedralGroup;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;

/**
 * The one rotation a placed generated block's model takes, used alike by collision and outline shapes, light
 * blocking, fluid occlusion, face culling, per-face light, and the renderer. Models are authored standing on the floor
 * with their front to the north; {@link DynamicBlockRotation} decides how the block's {@code facing} and
 * {@code attach_face} state turn them.
 */
public final class DynamicBlockOrientation {
	private static final Direction[] HORIZONTAL = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
	/** Bottom against a wall behind it: up becomes out of the wall (north), the front (north) points up. */
	static final OctahedralGroup WALL_TILT = find(Direction.UP, Direction.NORTH, Direction.NORTH, Direction.UP);
	/** Upside down under a ceiling, front still north. */
	static final OctahedralGroup CEILING_TILT = find(Direction.UP, Direction.DOWN, Direction.NORTH, Direction.NORTH);
	private static final OctahedralGroup[] YAW = new OctahedralGroup[4];
	private static final OctahedralGroup[][] TILTED = new OctahedralGroup[AttachFace.values().length][4];

	static {
		for (int index = 0; index < 4; index++) {
			YAW[index] = find(Direction.UP, Direction.UP, Direction.NORTH, HORIZONTAL[index]);
			for (AttachFace face : AttachFace.values()) {
				OctahedralGroup tilt = switch (face) {
					case FLOOR -> OctahedralGroup.IDENTITY;
					case WALL -> WALL_TILT;
					case CEILING -> CEILING_TILT;
				};
				TILTED[face.ordinal()][index] = then(tilt, YAW[index]);
			}
		}
	}

	private DynamicBlockOrientation() {
	}

	/** Turned about the vertical so the model's north side points to {@code facing}. */
	public static OctahedralGroup yaw(Direction facing) {
		return facing.getAxis().isHorizontal() ? YAW[index(facing)] : OctahedralGroup.IDENTITY;
	}

	public static OctahedralGroup of(DynamicBlockRotation rotation, AttachFace face, Direction facing) {
		if (!facing.getAxis().isHorizontal()) facing = Direction.NORTH;
		return switch (rotation) {
			case NONE -> OctahedralGroup.IDENTITY;
			case FACING -> YAW[index(facing)];
			case AXIS, ATTACHED -> TILTED[face.ordinal()][index(facing)];
		};
	}

	/** The orientation of a placed block of {@code definition} in carrier state {@code state}. */
	public static OctahedralGroup of(DynamicContentDefinition definition, BlockState state) {
		if (definition == null || definition.block() == null || !state.hasProperty(DynamicCarrierBlock.FACING)) {
			return OctahedralGroup.IDENTITY;
		}
		return of(definition.block().rotation(), state.getValue(DynamicCarrierBlock.ATTACH_FACE),
				state.getValue(DynamicCarrierBlock.FACING));
	}

	/** The world side the model's {@code modelSide} ends up on. */
	public static Direction toWorld(OctahedralGroup orientation, Direction modelSide) {
		return orientation.rotate(modelSide);
	}

	/** The model side that ends up on world side {@code worldSide}. */
	public static Direction toModel(OctahedralGroup orientation, Direction worldSide) {
		return orientation.inverse().rotate(worldSide);
	}

	private static int index(Direction facing) {
		return switch (facing) {
			case EAST -> 1;
			case SOUTH -> 2;
			case WEST -> 3;
			default -> 0;
		};
	}

	/** {@code first}, then {@code second}. */
	static OctahedralGroup then(OctahedralGroup first, OctahedralGroup second) {
		for (OctahedralGroup candidate : OctahedralGroup.values()) {
			boolean matches = true;
			for (Direction direction : Direction.values()) {
				if (candidate.rotate(direction) != second.rotate(first.rotate(direction))) {
					matches = false;
					break;
				}
			}
			if (matches) return candidate;
		}
		throw new IllegalStateException("Rotations do not compose");
	}

	/** The proper rotation taking {@code a} to {@code a2} and {@code b} to {@code b2}. */
	private static OctahedralGroup find(Direction a, Direction a2, Direction b, Direction b2) {
		for (OctahedralGroup candidate : OctahedralGroup.values()) {
			if (candidate.transformation().determinant() < 0) continue;
			if (candidate.rotate(a) == a2 && candidate.rotate(b) == b2) return candidate;
		}
		throw new IllegalStateException("No rotation takes " + a + " to " + a2 + " and " + b + " to " + b2);
	}
}
