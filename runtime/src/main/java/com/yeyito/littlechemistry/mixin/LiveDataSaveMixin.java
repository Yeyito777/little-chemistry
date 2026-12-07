package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.live.LiveRuntime;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Live features' {@code data()} is written with every world save (save-all, autosave, stop), not only every 5 s. */
@Mixin(MinecraftServer.class)
abstract class LiveDataSaveMixin {
	@Inject(method = "saveAllChunks", at = @At("HEAD"))
	private void littleChemistry$flushLiveData(boolean silent, boolean flush, boolean force,
			CallbackInfoReturnable<Boolean> callback) {
		LiveRuntime.flushData();
	}
}
