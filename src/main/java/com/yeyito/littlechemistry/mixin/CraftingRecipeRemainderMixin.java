package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla crafting recipes (and the crafter) leave a generated ingredient's {@code little_chemistry:craft_remainder},
 * now that a generated stack can fill a tag slot such as {@code #minecraft:planks}.
 */
@Mixin(CraftingRecipe.class)
interface CraftingRecipeRemainderMixin {
	@WrapOperation(method = "defaultCraftingReminder", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/item/Item;getCraftingRemainder()Lnet/minecraft/world/item/ItemStackTemplate;"))
	private static ItemStackTemplate littleChemistry$ingredientRemainder(Item item, Operation<ItemStackTemplate> original,
			@Local(argsOnly = true) CraftingInput input, @Local(ordinal = 0) int slot) {
		if (DynamicContentObjects.CRAFT_REMAINDER != null) {
			ItemStack stack = input.getItem(slot);
			ItemStackTemplate own = stack.get(DynamicContentObjects.CRAFT_REMAINDER);
			if (own != null) return own;
		}
		return original.call(item);
	}
}
