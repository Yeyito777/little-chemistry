package com.yeyito.littlechemistry.mixin.judge;

import com.yeyito.littlechemistry.crafting.WorkstationRecipeRejection;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A refusal barrier on a crafting result slot is information, never an item: nobody can take it. An inject (not an
 * override) so other mods' and hosts' result-slot rules still apply.
 */
@Mixin(ResultSlot.class)
public abstract class ResultSlotRefusalMixin extends Slot {
	protected ResultSlotRefusalMixin(Container container, int slot, int x, int y) {
		super(container, slot, x, y);
	}

	@Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$refusalIsNotAnItem(Player player, CallbackInfoReturnable<Boolean> cir) {
		if (WorkstationRecipeRejection.isDisplayStack(getItem())) cir.setReturnValue(false);
	}
}
