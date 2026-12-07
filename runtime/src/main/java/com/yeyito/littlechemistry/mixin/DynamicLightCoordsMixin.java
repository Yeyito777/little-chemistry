package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.yeyito.littlechemistry.client.screenfx.DynamicLights;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Moving light from carried generated content: every block-light lookup the renderers make (chunk meshing on worker
 * threads, block entities, particles, weather) is raised to the dynamic light at that block.
 */
@Mixin(LightCoordsUtil.class)
public abstract class DynamicLightCoordsMixin {
	@ModifyReturnValue(method = "getLightCoords(Lnet/minecraft/util/LightCoordsUtil$BrightnessGetter;Lnet/minecraft/world/level/BlockAndLightGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
			at = @At("RETURN"))
	private static int littleChemistry$dynamicLight(int packed, LightCoordsUtil.BrightnessGetter brightness,
			BlockAndLightGetter level, BlockState state, BlockPos pos) {
		return DynamicLights.apply(packed, pos);
	}
}
