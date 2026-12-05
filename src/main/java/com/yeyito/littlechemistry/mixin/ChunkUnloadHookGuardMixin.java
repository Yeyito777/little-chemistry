package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yeyito.littlechemistry.live.LiveHooks;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;

import java.util.function.BooleanSupplier;

/**
 * No generated hook handler runs while chunks are unloaded or saved. Unloading removes block entities and entities and
 * serializes them; a handler that reads the world there loads a chunk in the middle of the unload, which corrupts the
 * unload sets (the Dec 3 crashes in processUnloads) or, while stopping, waits forever on the closed chunk system.
 * Entity saves were already guarded ({@link EntitySaveGuardMixin}); this covers the whole unload and save pass.
 */
@Mixin(ChunkMap.class)
abstract class ChunkUnloadHookGuardMixin {
	@WrapMethod(method = "processUnloads")
	private void littleChemistry$unloadWithoutLiveHooks(BooleanSupplier haveTime, Operation<Void> original) {
		LiveHooks.suspendOnThisThread();
		try {
			original.call(haveTime);
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}

	@WrapMethod(method = "saveAllChunks")
	private void littleChemistry$saveAllWithoutLiveHooks(boolean flush, Operation<Void> original) {
		LiveHooks.suspendOnThisThread();
		try {
			original.call(flush);
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}

	@WrapMethod(method = "save(Lnet/minecraft/world/level/chunk/ChunkAccess;)Z")
	private boolean littleChemistry$saveWithoutLiveHooks(ChunkAccess chunk, Operation<Boolean> original) {
		LiveHooks.suspendOnThisThread();
		try {
			return original.call(chunk);
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}
}
