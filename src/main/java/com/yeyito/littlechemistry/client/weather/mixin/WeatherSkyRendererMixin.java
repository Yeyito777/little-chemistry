package com.yeyito.littlechemistry.client.weather.mixin;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.yeyito.littlechemistry.client.weather.WeatherAtmosphere;
import com.yeyito.littlechemistry.client.weather.WeatherSkyRenderer;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Invented sky objects after the vanilla sky; weather tints the stars, sun, and moon (a blood moon). */
@Mixin(SkyRenderer.class)
public abstract class WeatherSkyRendererMixin {
	private static final String WRITE_TRANSFORM = "Lnet/minecraft/client/renderer/DynamicGpuData;writeTransform(Lorg/joml/Matrix4f;Lorg/joml/Vector4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;";

	@Inject(method = "render", at = @At("RETURN"))
	private void littleChemistry$inventedSky(GpuBufferSlice skyFog, SkyRenderState state, CallbackInfo callback) {
		WeatherSkyRenderer.render(state);
	}

	@ModifyArg(method = "renderStars", at = @At(value = "INVOKE", target = WRITE_TRANSFORM), index = 1)
	private Vector4f littleChemistry$starTint(Vector4f color) {
		return tint(color, WeatherAtmosphere.starTint());
	}

	@ModifyArg(method = "renderSun", at = @At(value = "INVOKE", target = WRITE_TRANSFORM), index = 1)
	private Vector4f littleChemistry$sunTint(Vector4f color) {
		return tint(color, WeatherAtmosphere.sunTint());
	}

	@ModifyArg(method = "renderMoon", at = @At(value = "INVOKE", target = WRITE_TRANSFORM), index = 1)
	private Vector4f littleChemistry$moonTint(Vector4f color) {
		return tint(color, WeatherAtmosphere.moonTint());
	}

	@ModifyArg(method = "renderMoon", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/SkyRenderer;applyCelestialBodyTransform(Lcom/mojang/blaze3d/vertex/PoseStack;FF)Lorg/joml/Matrix4f;"),
			index = 2)
	private float littleChemistry$moonScale(float scale) {
		return scale * WeatherAtmosphere.moonScale();
	}

	@org.spongepowered.asm.mixin.Unique
	private static Vector4f tint(Vector4f color, Vector4f tint) {
		if (tint.x == 1 && tint.y == 1 && tint.z == 1 && tint.w == 1) return color;
		return new Vector4f(color.x * tint.x, color.y * tint.y, color.z * tint.z, color.w * tint.w);
	}
}
