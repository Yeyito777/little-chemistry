package com.yeyito.littlechemistry.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Keeps a placed block's carrier state properties (material sound, light level, light blocking) in line with its
 * definition. They are fixed when the block is placed, so a repaired or re-invented definition, or a block saved
 * before a property existed, would otherwise keep the old values forever.
 */
public final class DynamicBlockStateSync {
	private DynamicBlockStateSync() {
	}

	/**
	 * Brings the state at {@code position} in line with {@code current}. A light level the block's behavior changed at
	 * runtime is kept: only a level still equal to {@code previous}'s default follows the new default.
	 */
	static void reconcile(ServerLevel level, BlockPos position, BlockState state,
			DynamicContentDefinition previous, DynamicContentDefinition current) {
		BlockState wanted = wanted(level, position, state, previous, current);
		if (wanted != state) level.setBlock(position, wanted, Block.UPDATE_ALL);
	}

	static BlockState wanted(BlockGetter level, BlockPos position, BlockState state,
			DynamicContentDefinition previous, DynamicContentDefinition current) {
		if (!state.is(DynamicContentObjects.BLOCK)) return state;
		BlockState wanted = state;
		DynamicMaterial material = material(current);
		if (material != null) wanted = wanted.setValue(DynamicCarrierBlock.MATERIAL, material);
		int previousLight = previous == null ? -1 : lightLevel(previous);
		int currentLight = lightLevel(current);
		if (previousLight >= 0 && currentLight >= 0 && previousLight != currentLight
				&& state.getValue(DynamicCarrierBlock.LIGHT_LEVEL) == previousLight) {
			wanted = wanted.setValue(DynamicCarrierBlock.LIGHT_LEVEL, currentLight);
		}
		return wanted.setValue(DynamicCarrierBlock.OPAQUE, opaque(level, position, wanted));
	}

	/**
	 * True when every side of the placed block is covered by fully opaque faces: it then blocks light completely like
	 * stone, casting shadows and stopping skylight. Anything else lets light through like glass or a flower.
	 */
	public static boolean opaque(BlockGetter level, BlockPos position, BlockState state) {
		for (Direction side : Direction.values()) {
			if (!Block.isFaceFull(DynamicBlockOcclusion.occluder(level, position, state, side), side)) return false;
		}
		return true;
	}

	/** {@link #opaque(BlockGetter, BlockPos, BlockState)} for a single-cell block about to be placed facing {@code facing}. */
	public static boolean opaque(DynamicContentDefinition definition, Direction facing) {
		return opaque(definition, definition == null || definition.block() == null ? null
				: DynamicBlockOrientation.of(definition.block().rotation(),
						net.minecraft.world.level.block.state.properties.AttachFace.FLOOR, facing));
	}

	/** {@link #opaque(BlockGetter, BlockPos, BlockState)} for a single-cell block about to be placed as {@code state}. */
	public static boolean opaque(DynamicContentDefinition definition, BlockState state) {
		return opaque(definition, DynamicBlockOrientation.of(definition, state));
	}

	private static boolean opaque(DynamicContentDefinition definition, com.mojang.math.OctahedralGroup orientation) {
		if (definition == null || definition.block() == null || definition.block().assembly() != null
				|| definition.block().shape() == DynamicBlockShape.FENCE) {
			return false;
		}
		for (Direction side : Direction.values()) {
			if (!Block.isFaceFull(DynamicBlockOcclusion.occluder(definition, orientation, side), side)) return false;
		}
		return true;
	}

	private static DynamicMaterial material(DynamicContentDefinition definition) {
		if (definition.block() != null) return definition.block().material();
		return null;
	}

	private static int lightLevel(DynamicContentDefinition definition) {
		if (definition.block() != null) return definition.block().lightLevel();
		if (definition.item() != null && definition.item().placement() != null) return definition.item().placement().lightLevel();
		return -1;
	}
}
