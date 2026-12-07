package com.yeyito.littlechemistry.content;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Vanilla fire and lava for generated blocks. Fire keeps its odds per block type, and one carrier serves every
 * generated block, so the fire and lava mixins ask here by position for the definition's own odds. A generated block
 * that burns away is removed like vanilla wood (assemblies go whole; storage and workstations drop what they hold).
 * Natural forms placed by world generation burn by the same definition.
 */
public final class DynamicBlockFire {
	private DynamicBlockFire() {
	}

	/** The definition's ignite odds at {@code position}, 0 for anything else or a waterlogged block. */
	public static int igniteOdds(BlockGetter level, BlockPos position) {
		DynamicBlockProperties block = properties(level, position);
		return block == null ? 0 : block.igniteOdds();
	}

	public static int burnOdds(BlockGetter level, BlockPos position) {
		DynamicBlockProperties block = properties(level, position);
		return block == null ? 0 : block.burnOdds();
	}

	public static boolean flammable(BlockGetter level, BlockPos position) {
		return igniteOdds(level, position) > 0;
	}

	public static boolean lavaIgnites(BlockGetter level, BlockPos position) {
		DynamicBlockProperties block = properties(level, position);
		return block != null && block.lavaIgnites();
	}

	/** {@code FireBlock.getIgniteOdds(level, pos)} for generated neighbours: how readily fire appears in an air cell. */
	public static int igniteOddsAround(LevelReader level, BlockPos position) {
		if (!level.isEmptyBlock(position)) return 0;
		int odds = 0;
		for (Direction direction : Direction.values()) odds = Math.max(odds, igniteOdds(level, position.relative(direction)));
		return odds;
	}

	public static boolean flammableAround(BlockGetter level, BlockPos position) {
		for (Direction direction : Direction.values()) {
			if (flammable(level, position.relative(direction))) return true;
		}
		return false;
	}

	/**
	 * {@code FireBlock.checkBurnOut} for a generated block at {@code position}; false when it is not one (vanilla
	 * proceeds). Same odds and outcomes: the block either catches (becomes fire) or burns away.
	 */
	public static boolean burnOut(Level level, BlockPos position, int chance, RandomSource random, int age) {
		if (!generated(level.getBlockState(position))) return false;
		int odds = burnOdds(level, position);
		if (random.nextInt(chance) < odds) {
			if (random.nextInt(age + 10) < 5 && !level.isRainingAt(position)) {
				int newAge = Math.min(age + random.nextInt(5) / 4, 15);
				BlockState fire = BaseFireBlock.getState(level, position);
				if (fire.is(Blocks.FIRE)) fire = fire.setValue(FireBlock.AGE, newAge);
				level.setBlockAndUpdate(position, fire);
			} else {
				level.removeBlock(position, false);
			}
		}
		return true;
	}

	/** A generated block placed by hand (the carrier) or by world generation (natural cube and plant forms). */
	private static boolean generated(BlockState state) {
		return DynamicContentObjects.BLOCK != null && state.is(DynamicContentObjects.BLOCK)
				|| state.getBlock() instanceof com.yeyito.littlechemistry.worldgen.NaturalCubeBlock
				|| state.getBlock() instanceof com.yeyito.littlechemistry.worldgen.NaturalPlantBlock;
	}

	private static DynamicBlockProperties properties(BlockGetter level, BlockPos position) {
		BlockState state = level.getBlockState(position);
		DynamicContentDefinition definition;
		if (state.getBlock() instanceof com.yeyito.littlechemistry.worldgen.NaturalCubeBlock cube) {
			definition = cube.definition();
		} else if (state.getBlock() instanceof com.yeyito.littlechemistry.worldgen.NaturalPlantBlock plant) {
			if (state.getValue(com.yeyito.littlechemistry.worldgen.NaturalPlantBlock.WATERLOGGED)) return null;
			definition = plant.definition();
		} else {
			if (DynamicContentObjects.BLOCK == null || !state.is(DynamicContentObjects.BLOCK)
					|| state.getValue(DynamicCarrierBlock.WATERLOGGED)) return null;
			definition = DynamicCarrierBlock.definition(level, position);
		}
		return definition == null ? null : definition.block();
	}
}
