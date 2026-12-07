package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Generated items share a few carrier items, so {@code isSameItem} alone called any two inventions of one kind the same
 * item (a filter set to scoria let pumice through). Two stacks are the same item only when they carry the same content
 * id; damage and other components still do not matter, as in vanilla. Generated behavior code and vanilla's callers
 * (shift-click repeats, recipe-book filling, allays, trade hints, item-use continuation) all get the narrower answer.
 */
@Mixin(ItemStack.class)
public abstract class ItemStackIdentityMixin {
	@Inject(method = "isSameItem", at = @At("RETURN"), cancellable = true)
	private static void littleChemistry$sameInvention(ItemStack first, ItemStack second,
			CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValueZ() && !DynamicContentObjects.sameContent(first, second)) result.setReturnValue(false);
	}
}
