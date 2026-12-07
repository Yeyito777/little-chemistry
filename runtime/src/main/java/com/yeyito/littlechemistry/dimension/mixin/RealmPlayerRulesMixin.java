package com.yeyito.littlechemistry.dimension.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.yeyito.littlechemistry.dimension.RealmRespawns;
import com.yeyito.littlechemistry.dimension.RealmRulesEngine;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Realm respawn targets, and keep-inventory decided by the level the player died in. */
@Mixin(ServerPlayer.class)
public abstract class RealmPlayerRulesMixin {
	@Inject(method = "findRespawnPositionAndUseSpawnBlock", at = @At("HEAD"), cancellable = true)
	private void littlechemistry$realmRespawn(boolean consumeSpawnBlock, TeleportTransition.PostTeleportTransition post,
			CallbackInfoReturnable<TeleportTransition> callback) {
		TeleportTransition target = RealmRespawns.respawn((ServerPlayer) (Object) this, post);
		if (target != null) callback.setReturnValue(target);
	}

	@ModifyExpressionValue(method = "restoreFrom", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/gamerules/GameRules;get(Lnet/minecraft/world/level/gamerules/GameRule;)Ljava/lang/Object;"))
	private Object littlechemistry$deathLevelKeepsInventory(Object original, ServerPlayer oldPlayer, boolean restoreAll) {
		return original instanceof Boolean ? (Object) (Boolean) RealmRulesEngine.keepInventory(oldPlayer) : original;
	}
}
