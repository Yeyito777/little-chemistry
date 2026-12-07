package com.yeyito.littlechemistry.progression.mixin;

import com.yeyito.littlechemistry.progression.ProgressionPlayers;
import net.minecraft.advancements.triggers.InventoryChangeTrigger;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Obtain objectives and obtain-started quests re-count once per tick after any inventory change. */
@Mixin(InventoryChangeTrigger.class)
public abstract class InventoryChangeTriggerMixin {
	@Inject(method = "trigger(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/world/item/ItemStack;)V",
			at = @At("HEAD"))
	private void littlechemistry$inventoryChanged(ServerPlayer player, Inventory inventory, ItemStack changed, CallbackInfo ci) {
		ProgressionPlayers.inventoryChanged(player);
	}
}
