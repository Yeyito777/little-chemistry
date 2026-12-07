package com.yeyito.littlechemistry.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.yeyito.littlechemistry.client.screenfx.ScreenFxClient;
import com.yeyito.littlechemistry.client.screenfx.ScreenFxPost;
import com.yeyito.littlechemistry.screenfx.ScreenFxMixer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Screen effects: mix the frame before the camera updates, request the post shader, and shake/roll the view. */
@Mixin(GameRenderer.class)
public abstract class ScreenFxGameRendererMixin {
	@Inject(method = "update", at = @At("HEAD"))
	private void littleChemistry$beginScreenFx(DeltaTracker deltaTracker, CallbackInfo ci) {
		ScreenFxClient.beginFrame();
	}

	@Inject(method = "update", at = @At("TAIL"))
	private void littleChemistry$requestScreenFxPost(DeltaTracker deltaTracker, CallbackInfo ci) {
		ScreenFxPost.request((GameRenderer) (Object) this, ScreenFxClient.frame());
	}

	/** Runs for both the world and the first-person hand, like vanilla's hurt tilt. */
	@Inject(method = "bobHurt", at = @At("HEAD"))
	private void littleChemistry$shakeView(CameraRenderState cameraState, PoseStack poseStack, CallbackInfo ci) {
		ScreenFxMixer.Frame frame = ScreenFxClient.frame();
		if (!frame.moves()) return;
		if (frame.roll() != 0) poseStack.rotateDegrees(Axis.ZP, frame.roll());
		if (frame.shakePitch() != 0) poseStack.rotateDegrees(Axis.XP, frame.shakePitch());
		if (frame.shakeYaw() != 0) poseStack.rotateDegrees(Axis.YP, frame.shakeYaw());
	}
}
