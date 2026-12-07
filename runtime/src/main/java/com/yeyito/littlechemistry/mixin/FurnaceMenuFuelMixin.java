package com.yeyito.littlechemistry.mixin;

import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Lets furnace menus route runtime carrier fuels into the fuel slot by their logical burn duration. */
@Mixin(AbstractFurnaceMenu.class)
public abstract class FurnaceMenuFuelMixin {
	@Inject(method = "isFuel", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$isFuel(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
		Integer duration = com.yeyito.littlechemistry.content.DynamicFuel.burnDuration(stack);
		if (duration != null) callback.setReturnValue(duration > 0);
	}
}
