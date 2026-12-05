package com.yeyito.littlechemistry.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lets a lighter generated fluid spread over a denser one instead of flowing down into it. */
@Mixin(FlowingFluid.class)
public interface FlowingFluidInvoker {
	@Invoker("spreadToSides")
	void littleChemistry$spreadToSides(ServerLevel level, BlockPos pos, FluidState fluidState, BlockState state);
}
