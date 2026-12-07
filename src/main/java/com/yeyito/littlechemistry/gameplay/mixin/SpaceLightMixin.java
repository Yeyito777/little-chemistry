package com.yeyito.littlechemistry.gameplay.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Light lookups pack the position into a long with only 12 bits of y, so far above the build top the height wraps every
 * 4096 blocks and players, mobs and the held item flicker between lit and pitch black on the way to space. Any height
 * outside the packable range is clamped to its edge, which is above (or below) every possible world.
 */
@Mixin(LightEngine.class)
public abstract class SpaceLightMixin {
	@WrapOperation(method = "getLightValue(Lnet/minecraft/core/BlockPos;)I",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/core/BlockPos;asLong()J"))
	private long littleChemistry$clampHeight(BlockPos pos, Operation<Long> original) {
		int y = pos.getY();
		if (y > 2047 || y < -2048) return BlockPos.asLong(pos.getX(), Math.clamp(y, -2048, 2047), pos.getZ());
		return original.call(pos);
	}
}
