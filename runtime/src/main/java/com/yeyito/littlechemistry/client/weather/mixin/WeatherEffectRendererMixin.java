package com.yeyito.littlechemistry.client.weather.mixin;

import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.yeyito.littlechemistry.client.weather.WeatherPrecipitation;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Invented precipitation rides vanilla's weather pass: extracted, prepared, and drawn after vanilla's own (at every return: vanilla returns early when it is not raining). */
@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherEffectRendererMixin {
	@Inject(method = "extractRenderState", at = @At("RETURN"))
	private void littleChemistry$extractInvented(ClientLevel level, float partialTicks, Vec3 cameraPos,
			WeatherRenderState state, CallbackInfo callback) {
		WeatherPrecipitation.extract(level, partialTicks, cameraPos, state);
	}

	@Inject(method = "prepare", at = @At("RETURN"))
	private void littleChemistry$prepareInvented(Vec3 cameraPos, WeatherRenderState state, CallbackInfo callback) {
		WeatherPrecipitation.prepare(cameraPos, state);
	}

	@Inject(method = "render(Lnet/minecraft/client/renderer/state/level/WeatherRenderState;Lcom/mojang/renderpearl/api/commands/RenderPass;Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;)V",
			at = @At("RETURN"))
	private void littleChemistry$renderInvented(WeatherRenderState state, RenderPass pass, RenderPipeline pipeline,
			CallbackInfo callback) {
		WeatherPrecipitation.render(pass, pipeline);
	}
}
