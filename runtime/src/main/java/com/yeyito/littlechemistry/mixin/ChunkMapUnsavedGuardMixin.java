package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.yeyito.littlechemistry.live.ChunkThreadGuard;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Keeps ChunkMap's eager-save set single-threaded and unmodified while it is being walked. The set is a plain
 * LongLinkedOpenHashSet: an add from another thread, or a new key added while saveChunksEagerly iterates it, corrupts
 * its links and a later add on the server thread throws "Index -1 out of bounds" and stops the server. Off-thread marks
 * are moved to the server thread; marks made while the set is being walked are applied right after. Both are logged.
 */
@Mixin(ChunkMap.class)
abstract class ChunkMapUnsavedGuardMixin {
	@Shadow @Final private ServerLevel level;
	@Shadow @Final private LongSet chunksToEagerlySave;

	@Unique private boolean littleChemistry$walkingEagerSaves;
	@Unique private final LongArrayList littleChemistry$deferredUnsaved = new LongArrayList();

	@Shadow
	private void setChunkUnsaved(ChunkPos chunkPos) {
		throw new AssertionError();
	}

	@Inject(method = "setChunkUnsaved", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$guardUnsaved(ChunkPos chunkPos, CallbackInfo callback) {
		MinecraftServer server = level.getServer();
		if (!server.isSameThread()) {
			ChunkThreadGuard.offThread("ChunkMap.setChunkUnsaved (moved to the server thread)", chunkPos);
			callback.cancel();
			server.execute(() -> setChunkUnsaved(chunkPos));
			return;
		}
		if (littleChemistry$walkingEagerSaves) {
			long packed = chunkPos.pack();
			if (chunksToEagerlySave.contains(packed)) return;
			ChunkThreadGuard.duringEagerSave(chunkPos);
			littleChemistry$deferredUnsaved.add(packed);
			callback.cancel();
		}
	}

	@WrapMethod(method = "saveChunksEagerly")
	private void littleChemistry$walkEagerSaves(BooleanSupplier haveTime, Operation<Void> original) {
		littleChemistry$walkingEagerSaves = true;
		try {
			original.call(haveTime);
		} finally {
			littleChemistry$walkingEagerSaves = false;
			if (!littleChemistry$deferredUnsaved.isEmpty()) {
				chunksToEagerlySave.addAll(littleChemistry$deferredUnsaved);
				littleChemistry$deferredUnsaved.clear();
			}
		}
	}
}
