package com.yeyito.littlechemistry.client.ability.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import com.yeyito.littlechemistry.client.ability.AbilityBinds;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every in-world key and mouse button press goes through {@code KeyMapping.click} and every release through
 * {@code KeyMapping.set(key, false)}, whether or not a key mapping uses it: per-ability bindings listen there.
 */
@Mixin(KeyMapping.class)
abstract class KeyMappingAbilityBindsMixin {
	@Inject(method = "click", at = @At("HEAD"))
	private static void littleChemistry$abilityPress(InputConstants.Key key, CallbackInfo info) {
		AbilityBinds.pressed(key);
	}

	@Inject(method = "set", at = @At("HEAD"))
	private static void littleChemistry$abilityRelease(InputConstants.Key key, boolean down, CallbackInfo info) {
		if (!down) AbilityBinds.released(key);
	}

	@Inject(method = "releaseAll", at = @At("HEAD"))
	private static void littleChemistry$abilityReleaseAll(CallbackInfo info) {
		AbilityBinds.releaseAll();
	}
}
