package com.yeyito.littlechemistry.effect.mixin;

import com.yeyito.littlechemistry.effect.DynamicPotionBrewing;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Vanilla only brews registered reagents; invented potions' reagents brew too, and hoppers may insert them. */
@Mixin(BrewingStandBlockEntity.class)
public abstract class BrewingStandInventedPotionsMixin {
	@Inject(method = "isBrewable", at = @At("RETURN"), cancellable = true)
	private static void littleChemistry$brewInventedPotions(ServerLevel level, BrewingStandBlockEntity entity,
			CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValue()) return;
		ItemStack reagent = entity.getItem(3);
		if (reagent.isEmpty() || !DynamicPotionBrewing.isReagent(reagent)) return;
		for (int slot = 0; slot < 3; slot++) {
			if (DynamicPotionBrewing.brew(entity.getItem(slot), reagent) != null) {
				result.setReturnValue(true);
				return;
			}
		}
	}

	@Inject(method = "canPlaceItem", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$acceptInventedReagents(int slot, ItemStack stack, CallbackInfoReturnable<Boolean> result) {
		if (!result.getReturnValue() && slot == 3 && DynamicPotionBrewing.isReagent(stack)) result.setReturnValue(true);
	}
}
