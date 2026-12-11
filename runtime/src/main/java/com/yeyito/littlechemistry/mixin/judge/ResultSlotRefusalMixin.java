package com.yeyito.littlechemistry.mixin.judge;

import com.yeyito.littlechemistry.crafting.WorkstationRecipeRejection;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A refusal barrier on a crafting result slot is information, never an item: nobody can take it. ResultSlot does not
 * declare mayPickup, so this injects into Slot's (no override: other mods' result-slot rules still apply).
 */
@Mixin(Slot.class)
public abstract class ResultSlotRefusalMixin {
	@Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$refusalIsNotAnItem(Player player, CallbackInfoReturnable<Boolean> cir) {
		Slot slot = (Slot) (Object) this;
		if (slot instanceof ResultSlot && WorkstationRecipeRejection.isDisplayStack(slot.getItem())) cir.setReturnValue(false);
	}
}
