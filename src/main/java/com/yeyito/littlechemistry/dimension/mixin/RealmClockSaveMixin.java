package com.yeyito.littlechemistry.dimension.mixin;

import com.yeyito.littlechemistry.dimension.RealmClocks;
import net.minecraft.world.clock.PackedClockStates;
import net.minecraft.world.clock.ServerClockManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Keeps runtime realm clocks out of {@code world_clocks.dat}: a saved reference to a carrier the registries do not hold
 * yet at the next start would fail to decode the whole file. Their state is saved by {@link RealmClocks} instead.
 */
@Mixin(ServerClockManager.class)
public abstract class RealmClockSaveMixin {
	@Inject(method = "packState", at = @At("RETURN"), cancellable = true)
	private void littlechemistry$keepRuntimeClocksOut(CallbackInfoReturnable<PackedClockStates> callback) {
		PackedClockStates filtered = RealmClocks.split(callback.getReturnValue());
		if (filtered != null) callback.setReturnValue(filtered);
	}
}
