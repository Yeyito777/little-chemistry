package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicBlockFire;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lava sets fire beside generated blocks that lava ignites, like vanilla wood (the carrier cannot say so per block). */
@Mixin(LavaFluid.class)
public abstract class LavaFluidDynamicMixin {
	@Inject(method = "isFlammable", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$generatedLavaFuel(LevelReader level, BlockPos position,
			CallbackInfoReturnable<Boolean> callback) {
		if (!callback.getReturnValueZ() && level.hasChunkAt(position) && DynamicBlockFire.lavaIgnites(level, position)) {
			callback.setReturnValue(true);
		}
	}
}
