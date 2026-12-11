package com.yeyito.littlechemistry.modifier.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.yeyito.littlechemistry.modifier.Modifiers;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** "Sharp Iron Sword": modifier names (each in its colour) before a modified stack's name. */
@Mixin(ItemStack.class)
public abstract class ItemStackModifierNameMixin {
	@ModifyReturnValue(method = "getHoverName", at = @At("RETURN"))
	private Component littleChemistry$modifierPrefix(Component name) {
		if (Modifiers.COMPONENT == null || !Modifiers.display().namePrefix()) return name;
		return Modifiers.prefixed(Modifiers.data((ItemStack) (Object) this), name);
	}
}
