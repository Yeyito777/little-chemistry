package com.yeyito.littlechemistry.client.weather.mixin;

import com.yeyito.littlechemistry.client.weather.WeatherAtmosphere;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Client only: running invented weather bends the camera's sky, fog, cloud, star, and light attributes. */
@Mixin(EnvironmentAttributeProbe.class)
public abstract class WeatherEnvironmentProbeMixin {
	@Inject(method = "getValue", at = @At("RETURN"), cancellable = true)
	private <V> void littleChemistry$weather(EnvironmentAttribute<V> attribute, float partialTicks,
			CallbackInfoReturnable<V> callback) {
		V original = callback.getReturnValue();
		V changed = WeatherAtmosphere.modify((EnvironmentAttributeProbe) (Object) this, attribute, original);
		if (changed != original) callback.setReturnValue(changed);
	}
}
