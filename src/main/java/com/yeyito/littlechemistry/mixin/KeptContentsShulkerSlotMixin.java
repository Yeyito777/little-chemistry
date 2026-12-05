package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.KeptBlockContents;
import net.minecraft.world.inventory.ShulkerBoxSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A generated block holding kept items is refused by shulker box slots, like a filled shulker box. */
@Mixin(ShulkerBoxSlot.class)
abstract class KeptContentsShulkerSlotMixin {
	@Inject(method = "mayPlace", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$refusePacked(ItemStack stack, CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValueZ() && KeptBlockContents.isPacked(stack)) result.setReturnValue(false);
	}
}
