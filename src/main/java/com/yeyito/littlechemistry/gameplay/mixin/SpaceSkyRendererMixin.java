package com.yeyito.littlechemistry.gameplay.mixin;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.yeyito.littlechemistry.client.space.SpaceSkyRenderer;
import com.yeyito.littlechemistry.space.SkyPalette;
import com.yeyito.littlechemistry.space.SpaceAltitude;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the planet and atmosphere right after the vanilla sky; above the weather, rain no longer dims the sky. */
@Mixin(SkyRenderer.class)
public abstract class SpaceSkyRendererMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void littleChemistry$aboveTheWeather(ClientLevel level, float partialTicks, Camera camera,
			SkyRenderState state, CallbackInfo callback) {
		double t = SpaceAltitude.progress(camera.position().y);
		if (t > 0) state.rainBrightness += (1.0F - state.rainBrightness) * (float) SpaceAltitude.smoothstep(0.0, 0.15, t);
	}

	@Inject(method = "render", at = @At("TAIL"))
	private void littleChemistry$renderSpace(GpuBufferSlice skyFog, SkyRenderState state, CallbackInfo callback) {
		SpaceSkyRenderer.render(state);
	}

	@ModifyArg(method = "renderSun", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/SkyRenderer;applyCelestialBodyTransform(Lcom/mojang/blaze3d/vertex/PoseStack;FF)Lorg/joml/Matrix4f;"),
			index = 2)
	private float littleChemistry$sunInThinAir(float scale) {
		return scale * SkyPalette.sunScale(SpaceAltitude.progress(SpaceSkyRenderer.cameraY()));
	}
}
