package com.yeyito.littlechemistry.client.ability.mixin;

import com.yeyito.littlechemistry.client.ability.AbilityBinds;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.input.MouseButtonInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The modifiers held with each mouse button event, as the event carries them. */
@Mixin(MouseHandler.class)
abstract class MouseModifiersAbilityBindsMixin {
	@Inject(method = "onButton", at = @At("HEAD"))
	private void littleChemistry$abilityModifiers(long handle, MouseButtonInfo button, int action, CallbackInfo info) {
		AbilityBinds.eventModifiers(button.modifiers());
	}
}
