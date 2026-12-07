package com.yeyito.littlechemistry.client.ability.mixin;

import com.yeyito.littlechemistry.client.ability.AbilityBinds;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.input.KeyEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The modifiers held with each key event, as the event carries them: polling the keyboard when the press is handled
 * can already see a quick Shift released.
 */
@Mixin(KeyboardHandler.class)
abstract class KeyboardModifiersAbilityBindsMixin {
	@Inject(method = "keyPress", at = @At("HEAD"))
	private void littleChemistry$abilityModifiers(long handle, int action, KeyEvent event, CallbackInfo info) {
		AbilityBinds.eventModifiers(event.modifiers());
	}
}
