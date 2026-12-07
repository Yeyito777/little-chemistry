package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.space.SpaceAltitude;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla rains around the camera at any height; above the build top the weather is far below. */
@Mixin(WeatherEffectRenderer.class)
public abstract class SpaceWeatherMixin {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$noRainInTheStratosphere(ClientLevel level, float partialTicks, Vec3 cameraPos,
			WeatherRenderState state, CallbackInfo callback) {
		if (cameraPos.y > SpaceAltitude.ATMOSPHERE_START_Y) {
			state.intensity = 0.0F;
			callback.cancel();
		}
	}
}
