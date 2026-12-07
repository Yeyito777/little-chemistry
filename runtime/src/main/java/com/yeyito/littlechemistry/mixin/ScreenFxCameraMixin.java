package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.yeyito.littlechemistry.client.screenfx.ScreenFxClient;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Screen effects' field-of-view pulse/zoom (already scaled by the player's FOV Effects setting). */
@Mixin(Camera.class)
public abstract class ScreenFxCameraMixin {
	@ModifyReturnValue(method = "calculateFov", at = @At("RETURN"))
	private float littleChemistry$screenFxFov(float fov) {
		float scale = ScreenFxClient.frame().fovScale();
		return scale == 1.0F ? fov : fov * scale;
	}
}
