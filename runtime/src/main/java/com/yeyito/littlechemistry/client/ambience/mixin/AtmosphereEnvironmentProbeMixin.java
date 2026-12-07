package com.yeyito.littlechemistry.client.ambience.mixin;

import com.yeyito.littlechemistry.client.ambience.AtmosphereEnvironment;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Client only: the dimension's atmosphere look bends the camera's fog, sky, cloud, star, light, and music attributes. */
@Mixin(EnvironmentAttributeProbe.class)
public abstract class AtmosphereEnvironmentProbeMixin {
	@Inject(method = "getValue", at = @At("RETURN"), cancellable = true)
	private <V> void littleChemistry$atmosphere(EnvironmentAttribute<V> attribute, float partialTicks,
			CallbackInfoReturnable<V> callback) {
		V original = callback.getReturnValue();
		V changed = AtmosphereEnvironment.modify((EnvironmentAttributeProbe) (Object) this, attribute, original);
		if (changed != original) callback.setReturnValue(changed);
	}
}
