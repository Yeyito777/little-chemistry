package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.crafting.GeneratedIngredientMatching;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Shapeless recipes count items by holder, which never sees a generated stack's per-definition tags; a grid holding a
 * generated carrier is matched stack by stack instead. Grids without one keep vanilla's path.
 */
@Mixin(ShapelessRecipe.class)
abstract class ShapelessRecipeTagsMixin {
	@Shadow @Final private List<Ingredient> ingredients;

	@Inject(method = "matches(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Z",
			at = @At("HEAD"), cancellable = true)
	private void littleChemistry$matchGeneratedStacks(CraftingInput input, Level level, CallbackInfoReturnable<Boolean> result) {
		if (input.ingredientCount() != ingredients.size() || ingredients.size() < 2) return;
		if (!GeneratedIngredientMatching.hasCarrier(input.items())) return;
		result.setReturnValue(GeneratedIngredientMatching.matchesShapeless(ingredients, input.items()));
	}
}
