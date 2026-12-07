package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.yeyito.littlechemistry.fluid.DynamicFluids;
import com.yeyito.littlechemistry.fluid.DynamicLiquidBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A fluid carrier glows with the light level of the fluid bound to it (states cache light at bootstrap). */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateLightMixin {
	@Shadow public abstract Block getBlock();

	@ModifyReturnValue(method = "getLightEmission", at = @At("RETURN"))
	private int littleChemistry$generatedFluidLight(int original) {
		return getBlock() instanceof DynamicLiquidBlock fluid ? DynamicFluids.lightEmission(fluid.slot()) : original;
	}
}
