package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yeyito.littlechemistry.live.LiveHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;

/** A chunk leaving the level removes its block entities and tickers; no generated hook handler runs there. */
@Mixin(ServerLevel.class)
abstract class LevelUnloadHookGuardMixin {
	@WrapMethod(method = "unload")
	private void littleChemistry$unloadWithoutLiveHooks(LevelChunk chunk, Operation<Void> original) {
		LiveHooks.suspendOnThisThread();
		try {
			original.call(chunk);
		} finally {
			LiveHooks.resumeOnThisThread();
		}
	}
}
