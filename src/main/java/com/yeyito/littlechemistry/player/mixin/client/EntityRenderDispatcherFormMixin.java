package com.yeyito.littlechemistry.player.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yeyito.littlechemistry.client.PlayerFormRendering;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A transformed player is drawn as its shape instead of the player model. */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherFormMixin {
	@Inject(method = "submit", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$submitShape(EntityRenderState state, CameraRenderState camera, double x, double y, double z,
			PoseStack poseStack, SubmitNodeCollector nodes, CallbackInfo info) {
		if (state instanceof AvatarRenderState avatar && PlayerFormRendering.submitShape(
				(EntityRenderDispatcher) (Object) this, avatar, camera, x, y, z, poseStack, nodes)) {
			info.cancel();
		}
	}
}
