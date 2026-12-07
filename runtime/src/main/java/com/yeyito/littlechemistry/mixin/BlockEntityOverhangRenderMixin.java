package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.client.DynamicBlockOverhang;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Generated blocks whose model reaches past their cell draw from the globally rendered set (with their whole model
 * frustum-tested) instead of their section, which may be culled while the overhang is in view.
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityOverhangRenderMixin {
	@Redirect(method = "tryExtractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;shouldRenderOffScreen()Z"))
	private boolean littleChemistry$overhangOffScreen(BlockEntityRenderer<?, ?> renderer, BlockEntity blockEntity,
			float partialTicks, ModelFeatureRenderer.CrumblingOverlay breakProgress, boolean globallyRendered) {
		if (renderer.shouldRenderOffScreen()) return true;
		if (!DynamicBlockOverhang.offScreen(blockEntity)) return false;
		if (!globallyRendered) DynamicBlockOverhang.track(blockEntity);
		return true;
	}
}
