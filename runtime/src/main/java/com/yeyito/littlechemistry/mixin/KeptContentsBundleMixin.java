package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.KeptBlockContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Bundles refuse a generated block holding kept items, as they refuse a filled shulker box. */
@Mixin(BundleContents.class)
abstract class KeptContentsBundleMixin {
	@Inject(method = "canItemBeInBundle", at = @At("RETURN"), cancellable = true)
	private static void littleChemistry$refusePacked(ItemStack stack, CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValueZ() && KeptBlockContents.isPacked(stack)) result.setReturnValue(false);
	}
}
