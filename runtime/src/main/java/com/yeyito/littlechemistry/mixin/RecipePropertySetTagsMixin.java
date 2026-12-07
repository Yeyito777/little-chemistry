package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.crafting.GeneratedIngredientMatching;
import net.minecraft.core.Holder;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipePropertySet;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/** Furnace, smithing, and brewing slot routing accept a generated stack through its declared item tags. */
@Mixin(RecipePropertySet.class)
abstract class RecipePropertySetTagsMixin {
	@Shadow @Final private Set<Holder<Item>> items;

	@Inject(method = "test", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$acceptTaggedGenerated(ItemStack stack, CallbackInfoReturnable<Boolean> result) {
		if (!result.getReturnValueZ() && GeneratedIngredientMatching.inPropertySet(items, stack)) result.setReturnValue(true);
	}
}
