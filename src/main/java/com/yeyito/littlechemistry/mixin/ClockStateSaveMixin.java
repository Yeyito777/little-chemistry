package com.yeyito.littlechemistry.mixin;

import net.minecraft.world.clock.ClockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Generated content may run a world clock backward or stop it with a rate of zero or less, which the game itself allows
 * at runtime but cannot save (its codec only accepts a positive rate), so the next autosave crashed the server. The
 * running clock keeps its rate; only the saved copy falls back to normal speed.
 */
@Mixin(targets = "net.minecraft.world.clock.ServerClockManager$ServerClockInstance")
abstract class ClockStateSaveMixin {
	@Inject(method = "packState", at = @At("RETURN"), cancellable = true)
	private void littleChemistry$savableRate(CallbackInfoReturnable<ClockState> callback) {
		ClockState state = callback.getReturnValue();
		if (state != null && !(state.rate() > 0.0F && Float.isFinite(state.rate()))) {
			callback.setReturnValue(new ClockState(state.totalTicks(), state.partialTick(), 1.0F, state.paused()));
		}
	}
}
