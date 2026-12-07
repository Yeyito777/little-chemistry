package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.client.space.SpaceEnding;
import net.minecraft.client.sounds.MusicManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Background music waits while the ending's own music plays. */
@Mixin(MusicManager.class)
public abstract class SpaceMusicManagerMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$quietDuringEnding(CallbackInfo callback) {
		if (SpaceEnding.active()) callback.cancel();
	}
}
