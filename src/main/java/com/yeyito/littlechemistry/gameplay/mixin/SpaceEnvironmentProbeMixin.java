package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.client.space.SpaceAtmosphere;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeProbe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Client only: the camera's sky attributes change with altitude (sky colour, fog, stars, sunset, clouds). */
@Mixin(EnvironmentAttributeProbe.class)
public abstract class SpaceEnvironmentProbeMixin {
	@Inject(method = "getValue", at = @At("RETURN"), cancellable = true)
	private <V> void littleChemistry$altitude(EnvironmentAttribute<V> attribute, float partialTicks,
			CallbackInfoReturnable<V> callback) {
		V original = callback.getReturnValue();
		V changed = SpaceAtmosphere.modify((EnvironmentAttributeProbe) (Object) this, attribute, original);
		if (changed != original) callback.setReturnValue(changed);
	}
}
