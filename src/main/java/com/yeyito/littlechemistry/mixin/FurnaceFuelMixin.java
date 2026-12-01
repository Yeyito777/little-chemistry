package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicFuel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Makes the shared runtime item carriers honor the fuel duration of their logical definition. */
@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class FurnaceFuelMixin {
	@Inject(method = "getBurnDuration", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$burnDuration(ServerLevel level, ItemStack stack,
			CallbackInfoReturnable<Integer> callback) {
		Integer duration = DynamicFuel.burnDuration(stack);
		if (duration != null) callback.setReturnValue(duration);
	}

	@Inject(method = "canPlaceItem", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$canPlaceFuel(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
		if (slot != 1) return;
		Integer duration = DynamicFuel.burnDuration(stack);
		if (duration != null) callback.setReturnValue(duration > 0);
	}
}
