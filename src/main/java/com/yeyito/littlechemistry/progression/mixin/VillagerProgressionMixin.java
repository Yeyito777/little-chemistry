package com.yeyito.littlechemistry.progression.mixin;

import com.yeyito.littlechemistry.progression.InventedProfessions;
import com.yeyito.littlechemistry.progression.ProgressionTrades;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Invented trades and professions on villagers. */
@Mixin(Villager.class)
public abstract class VillagerProgressionMixin {
	@Inject(method = "mobInteract", at = @At("HEAD"))
	private void littlechemistry$reconcileTrades(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
		ProgressionTrades.reconcile((Villager) (Object) this);
	}

	@Inject(method = "updateTrades", at = @At("TAIL"))
	private void littlechemistry$levelTrades(ServerLevel level, CallbackInfo ci) {
		ProgressionTrades.reconcile((Villager) (Object) this);
	}

	@Inject(method = "customServerAiStep", at = @At("TAIL"))
	private void littlechemistry$inventedJob(ServerLevel level, CallbackInfo ci) {
		InventedProfessions.tick((Villager) (Object) this, level);
	}

	@Inject(method = "setVillagerData", at = @At("HEAD"), cancellable = true)
	private void littlechemistry$keepInventedJob(VillagerData data, CallbackInfo ci) {
		if (InventedProfessions.blocksReset((Villager) (Object) this, data)) ci.cancel();
	}

	@Inject(method = "getTypeName", at = @At("HEAD"), cancellable = true)
	private void littlechemistry$inventedName(CallbackInfoReturnable<Component> cir) {
		Component name = InventedProfessions.typeName((Villager) (Object) this);
		if (name != null) cir.setReturnValue(name);
	}
}
