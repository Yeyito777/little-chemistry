package com.yeyito.littlechemistry.client.sound;

import com.mojang.blaze3d.audio.SoundBuffer;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.sound.DynamicSound;
import com.yeyito.littlechemistry.sound.SoundRecipe;
import com.yeyito.littlechemistry.sound.SoundSynth;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Rendered PCM per recipe hash. Synthesis runs on one low-priority background thread, never on the render or sound
 * thread; a sound asked for before it is ready starts as soon as its buffer is (Minecraft attaches buffers
 * asynchronously anyway). Entries for recipes no longer in the catalog are dropped.
 */
final class DynamicSoundCache {
	static final AudioFormat FORMAT = new AudioFormat(SoundRecipe.SAMPLE_RATE, 16, 1, true, false);
	private static final Map<String, CompletableFuture<byte[]>> PCM = new ConcurrentHashMap<>();
	private static final ExecutorService SYNTH = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "Little Chemistry sound synthesis");
		thread.setDaemon(true);
		thread.setPriority(Thread.MIN_PRIORITY);
		return thread;
	});

	private DynamicSoundCache() {
	}

	static CompletableFuture<byte[]> pcm(DynamicSound sound) {
		return PCM.computeIfAbsent(sound.hash(), hash -> CompletableFuture.supplyAsync(() -> {
			long started = System.nanoTime();
			try {
				byte[] pcm = SoundSynth.renderPcm16(sound.recipe());
				LittleChemistry.LOGGER.info("Little Chemistry synthesized sound {} ({} s, {}) in {} ms", sound.id(),
						String.format(Locale.ROOT, "%.2f", sound.recipe().duration()), hash.substring(0, 12),
						(System.nanoTime() - started) / 1_000_000);
				return pcm;
			} catch (RuntimeException failure) {
				LittleChemistry.LOGGER.warn("Little Chemistry could not synthesize sound {}: {}", sound.id(),
						failure.getMessage());
				throw failure;
			}
		}, SYNTH));
	}

	/** A new OpenAL-ready buffer for a recipe hash; the sound buffer library caches it per hash. */
	static CompletableFuture<SoundBuffer> buffer(String hash) {
		CompletableFuture<byte[]> pcm = PCM.get(hash);
		if (pcm == null) {
			DynamicSound sound = DynamicSoundClient.soundByHash(hash);
			if (sound == null) return CompletableFuture.failedFuture(new IllegalStateException("Unknown sound " + hash));
			pcm = pcm(sound);
		}
		return pcm.thenApply(bytes -> {
			ByteBuffer data = ByteBuffer.allocateDirect(bytes.length).order(ByteOrder.LITTLE_ENDIAN);
			data.put(bytes).flip();
			return new SoundBuffer(data, FORMAT);
		});
	}

	static boolean ready(String hash) {
		CompletableFuture<byte[]> pcm = PCM.get(hash);
		return pcm != null && pcm.isDone() && !pcm.isCompletedExceptionally();
	}

	static void retain(Set<String> hashes) {
		PCM.keySet().removeIf(hash -> !hashes.contains(hash));
	}

	static void clear() {
		PCM.clear();
	}
}
