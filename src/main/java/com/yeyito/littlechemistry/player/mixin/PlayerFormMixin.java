package com.yeyito.littlechemistry.player.mixin;

import com.yeyito.littlechemistry.player.PlayerFormHolder;
import com.yeyito.littlechemistry.player.PlayerFormRuntime;
import com.yeyito.littlechemistry.player.PlayerFormState;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gives every player its form bookkeeping and updates it once per tick on each side. */
@Mixin(Player.class)
abstract class PlayerFormMixin implements PlayerFormHolder {
	@Unique
	private PlayerFormState littleChemistry$formState;

	@Override
	public PlayerFormState littleChemistry$forms() {
		// Lazily: dimension queries can arrive from super constructors before field initializers run.
		if (littleChemistry$formState == null) littleChemistry$formState = new PlayerFormState();
		return littleChemistry$formState;
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void littleChemistry$tickForms(CallbackInfo info) {
		PlayerFormRuntime.tick((Player) (Object) this);
	}
}
