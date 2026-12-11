package com.yeyito.littlechemistry.ladder.mixin;

import com.yeyito.littlechemistry.ladder.StationGate;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A crafting result stays put until its station's work is done; taking one starts the next craft's work. */
@Mixin(ResultSlot.class)
public abstract class ResultSlotStationMixin extends Slot {
	@Shadow @Final private CraftingContainer craftSlots;

	private ResultSlotStationMixin(Container container, int slot, int x, int y) {
		super(container, slot, x, y);
	}

	@Override
	public boolean mayPickup(Player player) {
		return StationGate.mayTake(craftSlots) && super.mayPickup(player);
	}

	@Inject(method = "onTake", at = @At("TAIL"))
	private void littleChemistry$startNextWork(Player player, ItemStack carried, CallbackInfo callback) {
		if (!player.level().isClientSide()) StationGate.taken(craftSlots);
	}
}
