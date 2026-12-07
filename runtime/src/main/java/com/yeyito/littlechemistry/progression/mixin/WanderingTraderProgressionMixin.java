package com.yeyito.littlechemistry.progression.mixin;

import com.yeyito.littlechemistry.progression.ProgressionTrades;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Invented wandering-trader offers. */
@Mixin(WanderingTrader.class)
public abstract class WanderingTraderProgressionMixin {
	@Inject(method = "mobInteract", at = @At("HEAD"))
	private void littlechemistry$reconcileTrades(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		ProgressionTrades.reconcile((WanderingTrader) (Object) this);
	}
}
