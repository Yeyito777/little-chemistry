package com.yeyito.littlechemistry.dimension.mixin;

import com.yeyito.littlechemistry.dimension.RealmRulesEngine;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Realms without hunger: food does not drain there. */
@Mixin(Player.class)
public abstract class RealmHungerMixin {
	@Inject(method = "causeFoodExhaustion", at = @At("HEAD"), cancellable = true)
	private void littlechemistry$noHunger(float amount, CallbackInfo callback) {
		if (!RealmRulesEngine.hungerDrains((Player) (Object) this)) callback.cancel();
	}
}
