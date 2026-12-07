package com.yeyito.littlechemistry.progression.mixin;

import com.yeyito.littlechemistry.progression.ProgressionPlayers;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.item.trading.MerchantOffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Completed trades count toward trade objectives. */
@Mixin(AbstractVillager.class)
public abstract class MerchantTradeMixin {
	@Inject(method = "notifyTrade", at = @At("HEAD"))
	private void littlechemistry$traded(MerchantOffer offer, CallbackInfo ci) {
		if (((AbstractVillager) (Object) this).getTradingPlayer() instanceof ServerPlayer player) {
			ProgressionPlayers.traded(player, offer);
		}
	}
}
