package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Opt-in behavior run on the server every tick for each placed block (an assembly's root cell), like a hopper,
 * furnace, or beacon ticks while its chunk is loaded. Return early when idle; one instance serves every placement, so
 * keep per-block state in {@link DynamicBlockState}.
 */
public interface BlockTickBehavior extends DynamicBehavior {
	void blockTick(ServerLevel level, BlockPos position, BlockState state, DynamicContentDefinition definition);
}
