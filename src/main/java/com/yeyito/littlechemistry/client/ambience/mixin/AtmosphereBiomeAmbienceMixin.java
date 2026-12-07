package com.yeyito.littlechemistry.client.ambience.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.yeyito.littlechemistry.client.ambience.AtmosphereEnvironment;
import net.minecraft.client.resources.sounds.BiomeAmbientSoundsHandler;
import net.minecraft.world.attribute.AmbientSounds;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** An atmosphere without vanilla ambience silences the biome's ambient loop, cave mood sounds, and additions. */
@Mixin(BiomeAmbientSoundsHandler.class)
public abstract class AtmosphereBiomeAmbienceMixin {
	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;getValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/world/phys/Vec3;)Ljava/lang/Object;"))
	private Object littleChemistry$atmosphereAmbience(Object value) {
		return AtmosphereEnvironment.vanillaAmbience() ? value : AmbientSounds.EMPTY;
	}
}
