package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.live.ChunkThreadGuard;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Logs (with a stack trace, once per call site) any change to a live server chunk made off the server thread: setBlock,
 * BlockEntity.setChanged and the like all end in markUnsaved. One field read and identity check per call.
 */
@Mixin(LevelChunk.class)
abstract class LevelChunkThreadGuardMixin {
	@Shadow @Final private Level level;

	/** Set once ChunkMap's save listener is attached; earlier marks (vanilla lights loading chunks off-thread) are fine. */
	@Unique private volatile boolean littleChemistry$listened;

	@Inject(method = "setUnsavedListener", at = @At("HEAD"))
	private void littleChemistry$markListened(CallbackInfo callback) {
		littleChemistry$listened = true;
	}

	@Inject(method = "markUnsaved", at = @At("HEAD"))
	private void littleChemistry$reportOffThread(CallbackInfo callback) {
		if (littleChemistry$listened && level instanceof ServerLevel serverLevel
				&& !serverLevel.getServer().isSameThread()) {
			ChunkThreadGuard.offThread("LevelChunk.markUnsaved", ((LevelChunk) (Object) this).getPos());
		}
	}
}
