package com.yeyito.littlechemistry.dimension.mixin;

import com.yeyito.littlechemistry.dimension.RealmRulesEngine;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.gamerules.GameRule;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Per-level game rule copies follow changes of the server's rules. */
@Mixin(MinecraftServer.class)
public abstract class RealmGameRuleChangedMixin {
	@Inject(method = "onGameRuleChanged", at = @At("HEAD"))
	private <T> void littlechemistry$rulesChanged(GameRule<T> rule, T value, CallbackInfo callback) {
		RealmRulesEngine.globalRulesChanged();
	}
}
