package com.yeyito.littlechemistry.dimension.mixin;

import com.yeyito.littlechemistry.dimension.DynamicDimensions;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

/** Marks the span in which the server iterates its levels, so realms are added and removed only outside it. */
@Mixin(MinecraftServer.class)
public abstract class RealmTickGuardMixin {
	@Inject(method = "tickChildren", at = @At("HEAD"))
	private void littlechemistry$levelsTicking(BooleanSupplier haveTime, CallbackInfo callback) {
		DynamicDimensions.levelsTicking(true);
	}

	@Inject(method = "tickChildren", at = @At("RETURN"))
	private void littlechemistry$levelsTicked(BooleanSupplier haveTime, CallbackInfo callback) {
		DynamicDimensions.levelsTicking(false);
	}
}
