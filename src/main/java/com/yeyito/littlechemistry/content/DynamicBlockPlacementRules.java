package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.runtime.Engine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Applies {@link DynamicBlockPlacement} to the carrier block: placement state, survival, and replacement. */
public final class DynamicBlockPlacementRules {
	private DynamicBlockPlacementRules() {
	}

	/**
	 * Attach face and facing for placing {@code definition} from {@code context}, or null when no allowed face has the
	 * support it needs. Blocks without placement rules keep the old behaviour (floor, facing the player if directional).
	 */
	public static @Nullable BlockState placementState(DynamicContentDefinition definition, BlockPlaceContext context,
			BlockState state) {
		DynamicBlockProperties block = definition.block();
		DynamicBlockPlacement placement = block.placement();
		Direction toward = context.getHorizontalDirection().getOpposite();
		if (placement == null) {
			return block.facesPlayer() ? state.setValue(DynamicCarrierBlock.FACING, toward) : state;
		}
		Identifier contentId = context.getItemInHand().get(DynamicContentObjects.CONTENT_ID);
		if (placement.rotation() == DynamicBlockRotation.AXIS) {
			Direction clicked = context.getClickedFace();
			DynamicBlockAttach face = clicked.getAxis().isVertical() ? DynamicBlockAttach.FLOOR : DynamicBlockAttach.WALL;
			Direction facing = clicked.getAxis() == Direction.Axis.X ? Direction.EAST
					: clicked.getAxis() == Direction.Axis.Z ? Direction.SOUTH : Direction.NORTH;
			BlockState placed = state.setValue(DynamicCarrierBlock.ATTACH_FACE, face.face())
					.setValue(DynamicCarrierBlock.FACING, facing);
			return supported(placement, context.getLevel(), context.getClickedPos(), face, facing, contentId)
					? placed : null;
		}
		for (Direction towardSupport : candidates(context)) {
			DynamicBlockAttach face = DynamicBlockAttach.toward(towardSupport);
			if (!placement.allows(face)) continue;
			Direction facing = face == DynamicBlockAttach.WALL ? towardSupport.getOpposite()
					: block.facesPlayer() ? toward : Direction.NORTH;
			if (!supported(placement, context.getLevel(), context.getClickedPos(), face, facing, contentId)) continue;
			return state.setValue(DynamicCarrierBlock.ATTACH_FACE, face.face()).setValue(DynamicCarrierBlock.FACING, facing);
		}
		return null;
	}

	/** The clicked face's support first (vines go on the wall you click), then the way the player looks. */
	private static List<Direction> candidates(BlockPlaceContext context) {
		List<Direction> result = new ArrayList<>(7);
		if (!context.replacingClickedOnBlock()) result.add(context.getClickedFace().getOpposite());
		for (Direction direction : context.getNearestLookingDirections()) {
			if (!result.contains(direction)) result.add(direction);
		}
		return result;
	}

	private static boolean supported(DynamicBlockPlacement placement, LevelReader level, BlockPos position,
			DynamicBlockAttach face, Direction facing, Identifier contentId) {
		return placement.supported(level, position, face, facing, contentId);
	}

	/** Whether the placed block at {@code position} still has its support. Assembly members follow their root. */
	public static boolean canSurvive(@Nullable DynamicContentDefinition definition, BlockState state, LevelReader level,
			BlockPos position) {
		if (definition == null || definition.block() == null) return true;
		DynamicBlockPlacement placement = definition.block().placement();
		if (placement == null || !placement.needsSupport()) return true;
		if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity entity)
				|| !entity.assemblyOffset().equals(BlockPos.ZERO)) {
			return true;
		}
		return placement.supported(level, position, DynamicBlockAttach.of(state.getValue(DynamicCarrierBlock.ATTACH_FACE)),
				state.getValue(DynamicCarrierBlock.FACING), entity.contentId());
	}

	/** Whether a change beside the block on {@code direction} could take its support away. */
	public static boolean supportChanged(BlockState state, BlockGetter level, BlockPos position, Direction direction) {
		if (direction == Direction.DOWN) return true;
		AttachFace face = state.getValue(DynamicCarrierBlock.ATTACH_FACE);
		return face != AttachFace.FLOOR && direction == DynamicBlockPlacement.supportSide(DynamicBlockAttach.of(face),
				state.getValue(DynamicCarrierBlock.FACING));
	}

	/** Like grass: another placement may replace it, except with the same block. */
	public static boolean replaceable(BlockPlaceContext context) {
		DynamicContentDefinition definition = DynamicCarrierBlock.definition(context.getLevel(), context.getClickedPos());
		if (definition == null || definition.block() == null || definition.block().placement() == null
				|| !definition.block().placement().replaceable()) {
			return false;
		}
		if (definition.block().assembly() != null) return false;
		Identifier held = context.getItemInHand().get(DynamicContentObjects.CONTENT_ID);
		return context.getItemInHand().isEmpty()
				|| !Objects.equals(held, Engine.id(definition.name()));
	}
}
