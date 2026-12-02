package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RepairItemRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Objects;

/** Generated items share carrier items: only identical ones repair each other, and the result keeps its identity. */
@Mixin(RepairItemRecipe.class)
public abstract class RepairItemRecipeMixin {
	@Inject(method = "canCombine", at = @At("RETURN"), cancellable = true)
	private static void littleChemistry$sameContentOnly(ItemStack first, ItemStack second,
			CallbackInfoReturnable<Boolean> result) {
		if (result.getReturnValue() && !Objects.equals(first.get(DynamicContentObjects.CONTENT_ID),
				second.get(DynamicContentObjects.CONTENT_ID))) result.setReturnValue(false);
	}

	@Inject(method = "assemble(Lnet/minecraft/world/item/crafting/CraftingInput;)Lnet/minecraft/world/item/ItemStack;",
			at = @At("RETURN"), cancellable = true)
	private void littleChemistry$keepIdentity(CraftingInput input, CallbackInfoReturnable<ItemStack> result) {
		ItemStack repaired = result.getReturnValue();
		for (int slot = 0; slot < input.size() && !repaired.isEmpty(); slot++) {
			ItemStack source = input.getItem(slot);
			if (DynamicContentObjects.definition(source) == null) continue;
			ItemStack copy = source.copyWithCount(1);
			copy.setDamageValue(repaired.getDamageValue());
			copy.set(DataComponents.ENCHANTMENTS, repaired.getOrDefault(DataComponents.ENCHANTMENTS,
					net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY));
			result.setReturnValue(copy);
			return;
		}
	}
}
