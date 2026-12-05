package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/**
 * One block of a generated fluid on the server: where it is, whether it is a source, and its definition. Use the
 * level directly for anything else.
 */
public record DynamicFluidContext(ServerLevel level, BlockPos pos, FluidState fluidState,
		DynamicContentDefinition definition) {
	public DynamicFluidSpec spec() {
		return definition.fluid();
	}

	public boolean isSource() {
		return fluidState.isSource();
	}

	/** 8 for a source or falling column, down to 1 at the end of a run. */
	public int amount() {
		return fluidState.getAmount();
	}

	/** Replaces this fluid block, e.g. with a solid it cools into. */
	public void setBlock(BlockState state) {
		level.setBlockAndUpdate(pos, state);
	}

	public void remove() {
		level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
	}
}
