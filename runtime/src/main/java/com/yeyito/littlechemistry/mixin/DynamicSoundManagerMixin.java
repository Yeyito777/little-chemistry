package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.client.sound.DynamicSoundClient;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Resolves content sound ids ({@code little_chemistry:dyn/...}) from the synchronized catalog. */
@Mixin(SoundManager.class)
public abstract class DynamicSoundManagerMixin {
	@Inject(method = "getSoundEvent", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$contentSound(Identifier location,
			CallbackInfoReturnable<WeighedSoundEvents> callback) {
		WeighedSoundEvents events = DynamicSoundClient.soundEvent(location);
		if (events != null) callback.setReturnValue(events);
	}
}
