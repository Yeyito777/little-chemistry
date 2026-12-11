package com.yeyito.littlechemistry.ladder.mixin;

import com.yeyito.littlechemistry.ladder.StationGate;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Taking a crafting result starts the next craft's station work (the gate itself is {@link SlotStationMixin}). */
@Mixin(ResultSlot.class)
public abstract class ResultSlotStationMixin {
	@Shadow @Final private CraftingContainer craftSlots;

	@Inject(method = "onTake", at = @At("TAIL"))
	private void littleChemistry$startNextWork(Player player, ItemStack carried, CallbackInfo callback) {
		if (!player.level().isClientSide()) StationGate.taken(craftSlots);
	}
}
