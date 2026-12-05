package com.yeyito.littlechemistry.effect.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.yeyito.littlechemistry.effect.DynamicPotionBrewing;
import net.minecraft.world.item.crafting.BrewingInput;
import net.minecraft.world.item.crafting.RecipeInput;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

/** The brewing stand finds invented potions' recipes through the RecipeManager like data-pack brewing recipes. */
@Mixin(RecipeManager.class)
public abstract class PotionBrewingRecipeMixin {
	@ModifyReturnValue(method = "getRecipeFor(Lnet/minecraft/world/item/crafting/RecipeType;Lnet/minecraft/world/item/crafting/RecipeInput;Lnet/minecraft/world/level/Level;)Ljava/util/Optional;",
			at = @At("RETURN"))
	private Optional<?> littleChemistry$inventedPotions(Optional<?> original, @Local(argsOnly = true) RecipeType<?> type,
			@Local(argsOnly = true) RecipeInput input) {
		if (original.isPresent() || type != RecipeType.BREWING || !(input instanceof BrewingInput brewing)) return original;
		return DynamicPotionBrewing.find(brewing);
	}
}
