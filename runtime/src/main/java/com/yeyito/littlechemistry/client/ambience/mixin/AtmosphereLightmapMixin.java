package com.yeyito.littlechemistry.client.ambience.mixin;

import com.yeyito.littlechemistry.client.ambience.AtmosphereEnvironment;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The atmosphere look's block light, crushed blacks, and Brightness clamp, applied to the lightmap inputs. */
@Mixin(LightmapRenderStateExtractor.class)
public abstract class AtmosphereLightmapMixin {
	@Inject(method = "extract", at = @At("TAIL"))
	private void littleChemistry$atmosphere(LightmapRenderState state, float partialTicks, CallbackInfo callback) {
		AtmosphereEnvironment.lightmap(state);
	}
}
