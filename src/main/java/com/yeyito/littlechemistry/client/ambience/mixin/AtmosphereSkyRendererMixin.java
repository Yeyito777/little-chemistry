package com.yeyito.littlechemistry.client.ambience.mixin;

import com.yeyito.littlechemistry.client.ambience.AtmosphereEnvironment;
import net.minecraft.client.renderer.SkyRenderer;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** A hidden sky fades out the sun and moon (stars and sunrise glow fade through environment attributes). */
@Mixin(SkyRenderer.class)
public abstract class AtmosphereSkyRendererMixin {
	private static final String WRITE_TRANSFORM = "Lnet/minecraft/client/renderer/DynamicGpuData;writeTransform(Lorg/joml/Matrix4f;Lorg/joml/Vector4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;";

	@ModifyArg(method = "renderSun", at = @At(value = "INVOKE", target = WRITE_TRANSFORM), index = 1)
	private Vector4f littleChemistry$atmosphereSun(Vector4f color) {
		return fade(color);
	}

	@ModifyArg(method = "renderMoon", at = @At(value = "INVOKE", target = WRITE_TRANSFORM), index = 1)
	private Vector4f littleChemistry$atmosphereMoon(Vector4f color) {
		return fade(color);
	}

	@org.spongepowered.asm.mixin.Unique
	private static Vector4f fade(Vector4f color) {
		float alpha = AtmosphereEnvironment.celestialAlpha();
		return alpha >= 1 ? color : new Vector4f(color.x, color.y, color.z, color.w * alpha);
	}
}
