package com.yeyito.littlechemistry.mixin;

import com.mojang.blaze3d.audio.SoundBuffer;
import com.yeyito.littlechemistry.client.sound.DynamicSoundClient;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Content sound files ({@code little_chemistry:sounds/dynpcm/<hash>.ogg}) come from the synthesis cache instead of
 * the resource manager. They live in vanilla's own buffer cache so one OpenAL buffer serves every play and a sound
 * engine reload frees them; buffers of sounds no longer in the catalog are freed as new ones arrive.
 */
@Mixin(SoundBufferLibrary.class)
public abstract class DynamicSoundBufferMixin {
	@Shadow @Final private Map<Identifier, CompletableFuture<SoundBuffer>> cache;

	@Inject(method = "getCompleteBuffer", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$contentBuffer(Identifier location,
			CallbackInfoReturnable<CompletableFuture<SoundBuffer>> callback) {
		if (!DynamicSoundClient.isPcmPath(location)) return;
		CompletableFuture<SoundBuffer> existing = cache.get(location);
		if (existing != null && !existing.isCompletedExceptionally()) {
			callback.setReturnValue(existing);
			return;
		}
		DynamicSoundClient.pruneBuffers(cache);
		CompletableFuture<SoundBuffer> buffer = DynamicSoundClient.buffer(location);
		if (buffer == null) return;
		cache.put(location, buffer);
		callback.setReturnValue(buffer);
	}
}
