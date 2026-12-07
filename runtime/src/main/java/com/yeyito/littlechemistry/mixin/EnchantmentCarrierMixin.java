package com.yeyito.littlechemistry.mixin;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** {@code /enchant} and loot enchanting test the carrier holder directly; ask the stack so generated tags count. */
@Mixin(Enchantment.class)
abstract class EnchantmentCarrierMixin {
	@Inject(method = "canEnchant", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$generatedTags(ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
		if (!callback.getReturnValueZ() && ((Enchantment) (Object) this).isSupportedItem(stack)) {
			callback.setReturnValue(true);
		}
	}
}
