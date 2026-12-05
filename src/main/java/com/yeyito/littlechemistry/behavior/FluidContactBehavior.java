package com.yeyito.littlechemistry.behavior;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

/**
 * Invoked on the server when a block of the generated fluid is placed or updated next to a different fluid (water,
 * lava, another generated fluid, or any modded fluid) that no declarative {@code DynamicFluidContact} covers. Return the
 * block this fluid block becomes (it replaces the fluid at {@code fluid.pos()}), or null to leave it. The callback may
 * also change the world around it, e.g. the other fluid at {@code otherPos}.
 */
public interface FluidContactBehavior extends DynamicBehavior {
	@Nullable BlockState fluidContact(DynamicFluidContext fluid, BlockPos otherPos, FluidState other);
}
