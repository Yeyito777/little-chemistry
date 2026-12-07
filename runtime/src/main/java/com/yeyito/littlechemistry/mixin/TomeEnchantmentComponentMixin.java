package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.enchantment.DynamicEnchantments;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A generated enchantment tome stores its enchantment like an enchanted book (anvils read and combine it). */
@Mixin(EnchantmentHelper.class)
public abstract class TomeEnchantmentComponentMixin {
	@Inject(method = "getComponentType", at = @At("HEAD"), cancellable = true)
	private static void littleChemistry$tomeStores(ItemStack stack,
			CallbackInfoReturnable<DataComponentType<ItemEnchantments>> result) {
		if (DynamicEnchantments.isTome(stack)) result.setReturnValue(DataComponents.STORED_ENCHANTMENTS);
	}
}
