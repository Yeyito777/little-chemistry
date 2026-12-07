package com.yeyito.littlechemistry.dimension.mixin;

import com.yeyito.littlechemistry.dimension.RealmRulesEngine;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gamerules.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Per-level game rules: a level with realm rule overrides sees the server's rules with its overrides. */
@Mixin(ServerLevel.class)
public abstract class RealmGameRulesMixin {
	@Inject(method = "getGameRules", at = @At("RETURN"), cancellable = true)
	private void littlechemistry$levelRules(CallbackInfoReturnable<GameRules> callback) {
		GameRules rules = RealmRulesEngine.gameRules((ServerLevel) (Object) this, callback.getReturnValue());
		if (rules != callback.getReturnValue()) callback.setReturnValue(rules);
	}

	@Inject(method = "advanceWeatherCycle", at = @At("HEAD"), cancellable = true)
	private void littlechemistry$realmWeather(org.spongepowered.asm.mixin.injection.callback.CallbackInfo callback) {
		if (com.yeyito.littlechemistry.dimension.RealmWeather.tick((ServerLevel) (Object) this)) callback.cancel();
	}
}
