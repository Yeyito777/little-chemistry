package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.yeyito.littlechemistry.client.screenfx.ScreenFxClient;
import com.yeyito.littlechemistry.screenfx.ScreenFxMixer;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Screen effects' fog: pulls fog nearer and toward its colour by the effect's weight, over whatever fog applies. */
@Mixin(FogRenderer.class)
public abstract class ScreenFxFogMixin {
	@ModifyReturnValue(method = "setupFog", at = @At("RETURN"))
	private FogData littleChemistry$screenFxFog(FogData fog) {
		var layers = ScreenFxClient.frame().fogs();
		if (layers.isEmpty()) return fog;
		for (ScreenFxMixer.Fog layer : layers) {
			float end = ScreenFxMixer.fogEnd(fog.environmentalEnd, layer);
			fog.environmentalStart = ScreenFxMixer.fogStart(fog.environmentalStart, end, layer);
			fog.environmentalEnd = end;
			fog.skyEnd = Math.min(fog.skyEnd, ScreenFxMixer.fogEnd(fog.skyEnd, layer));
			fog.cloudEnd = Math.min(fog.cloudEnd, ScreenFxMixer.fogEnd(fog.cloudEnd, layer));
			float w = Math.max(0, Math.min(1, layer.weight()));
			int rgb = layer.rgb();
			fog.color.set(
					fog.color.x() + (((rgb >> 16) & 255) / 255.0F - fog.color.x()) * w,
					fog.color.y() + (((rgb >> 8) & 255) / 255.0F - fog.color.y()) * w,
					fog.color.z() + ((rgb & 255) / 255.0F - fog.color.z()) * w,
					fog.color.w());
		}
		return fog;
	}
}
