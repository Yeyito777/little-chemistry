package com.yeyito.littlechemistry.client.sound;

import com.mojang.blaze3d.audio.SoundBuffer;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.sound.DynamicSound;
import com.yeyito.littlechemistry.sound.DynamicSoundEvents;
import com.yeyito.littlechemistry.sound.DynamicSoundLoopPayload;
import com.yeyito.littlechemistry.sound.DynamicSounds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.entity.Entity;
import org.jspecify.annotations.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Plays content sounds through Minecraft's own sound engine with no resource reload: the sound manager resolves
 * {@code little_chemistry:dyn/<content>/<sound>} from the synchronized catalog into a one-entry sound event whose file
 * is {@code little_chemistry:dynpcm/<hash>}, and the buffer library takes that file's PCM from the synthesis cache
 * instead of an .ogg. Positional attenuation, volume categories, subtitles, pausing, and the channel budget are all
 * vanilla's. Sounds of the current catalog up to 12 s are pre-rendered in the background when it changes.
 */
public final class DynamicSoundClient {
	public static final String PCM_PREFIX = "dynpcm/";
	private static final double PREWARM_SECONDS = 12.0;
	private static final Map<Identifier, Cached> EVENTS = new ConcurrentHashMap<>();
	private static final Map<String, Integer> PLAY_LOGS = new ConcurrentHashMap<>();
	private static final Set<SoundInstance> LOGGED = Collections.newSetFromMap(new WeakHashMap<>());
	private static volatile Map<String, DynamicSound> byHash = Map.of();
	private static volatile List<DynamicContentDefinition> seenCatalog = List.of();
	private static boolean listening;

	private DynamicSoundClient() {
	}

	private record Cached(String hash, String subtitle, float range, WeighedSoundEvents events) {
	}

	public static void initialize() {
		ClientPlayNetworking.registerGlobalReceiver(DynamicSoundLoopPayload.TYPE,
				(payload, context) -> DynamicSoundLoopsClient.receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			refreshCatalog();
			if (!listening) {
				listening = true;
				client.getSoundManager().addListener((instance, events, range) -> {
					// Vanilla re-notifies listeners every 10 ticks while a loop plays: log each instance once.
					if (DynamicSoundEvents.isDynamic(instance.getIdentifier()) && LOGGED.add(instance)) {
						logPlay(instance.getIdentifier(), instance.getX(), instance.getY(), instance.getZ());
					}
				});
			}
			DynamicSoundLoopsClient.tick(client);
		});
		ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof DynamicBlockEntity dynamic) DynamicSoundLoopsClient.blockLoaded(dynamic);
		});
		ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof DynamicBlockEntity dynamic) DynamicSoundLoopsClient.blockUnloaded(dynamic);
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(DynamicSoundLoopsClient::clear));
		DynamicSounds.installClientBridge(new DynamicSounds.ClientBridge() {
			@Override
			public void loop(@Nullable Entity entity, @Nullable BlockPos pos, DynamicSoundEvents.Resolved sound,
					float volume, float pitch) {
				Minecraft client = Minecraft.getInstance();
				if (client.isSameThread()) DynamicSoundLoopsClient.bridgeLoop(entity, pos, sound, volume, pitch);
				else client.execute(() -> DynamicSoundLoopsClient.bridgeLoop(entity, pos, sound, volume, pitch));
			}

			@Override
			public void stop(@Nullable Entity entity, @Nullable BlockPos pos, DynamicSoundEvents.Resolved sound) {
				Minecraft client = Minecraft.getInstance();
				if (client.isSameThread()) DynamicSoundLoopsClient.bridgeStop(entity, pos, sound);
				else client.execute(() -> DynamicSoundLoopsClient.bridgeStop(entity, pos, sound));
			}
		});
	}

	/** {@code SoundManager.getSoundEvent} for content sound ids; null for every other id. */
	public static @Nullable WeighedSoundEvents soundEvent(Identifier id) {
		if (!DynamicSoundEvents.isDynamic(id)) return null;
		DynamicSoundEvents.Resolved resolved = DynamicSoundEvents.resolve(id);
		if (resolved == null) return null;
		DynamicSound sound = resolved.sound();
		Cached cached = EVENTS.get(id);
		if (cached != null && cached.hash().equals(sound.hash()) && cached.subtitle().equals(sound.subtitle())
				&& cached.range() == sound.range()) {
			return cached.events();
		}
		WeighedSoundEvents events = new WeighedSoundEvents(id, sound.subtitle());
		events.addSound(new Sound(LittleChemistry.id(PCM_PREFIX + sound.hash()), ConstantFloat.of(1.0F),
				ConstantFloat.of(1.0F), 1, Sound.Type.FILE, false, false, Math.max(1, Math.round(sound.range()))));
		EVENTS.put(id, new Cached(sound.hash(), sound.subtitle(), sound.range(), events));
		DynamicSoundCache.pcm(sound);
		return events;
	}

	private static final String PCM_FILE_PREFIX = "sounds/" + PCM_PREFIX;

	/** Whether a sound file path is a content sound's {@code little_chemistry:sounds/dynpcm/<hash>.ogg}. */
	public static boolean isPcmPath(Identifier path) {
		return LittleChemistry.MOD_ID.equals(path.getNamespace()) && path.getPath().startsWith(PCM_FILE_PREFIX)
				&& path.getPath().endsWith(".ogg");
	}

	private static String pcmHash(Identifier path) {
		String file = path.getPath();
		return file.substring(PCM_FILE_PREFIX.length(), file.length() - 4);
	}

	/** {@code SoundBufferLibrary.getCompleteBuffer} for a content sound file; null for every other file. */
	public static @Nullable CompletableFuture<SoundBuffer> buffer(Identifier path) {
		return isPcmPath(path) ? DynamicSoundCache.buffer(pcmHash(path)) : null;
	}

	/** Frees the OpenAL buffers of content sounds that left the catalog (from the sound buffer library's cache). */
	public static void pruneBuffers(Map<Identifier, CompletableFuture<SoundBuffer>> cache) {
		Map<String, DynamicSound> current = byHash;
		cache.entrySet().removeIf(entry -> {
			if (!isPcmPath(entry.getKey()) || current.containsKey(pcmHash(entry.getKey()))) return false;
			entry.getValue().thenAccept(SoundBuffer::discardAlBuffer);
			return true;
		});
	}

	static @Nullable DynamicSound soundByHash(String hash) {
		return byHash.get(hash);
	}

	/** Notices catalog changes: indexes sounds by hash, forgets removed ones, and pre-renders short ones. */
	private static void refreshCatalog() {
		List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
		if (catalog == seenCatalog) return;
		seenCatalog = catalog;
		Map<String, DynamicSound> next = new HashMap<>();
		for (DynamicContentDefinition definition : catalog) {
			for (DynamicSound sound : definition.sounds()) next.put(sound.hash(), sound);
		}
		byHash = Map.copyOf(next);
		Set<String> hashes = next.keySet();
		DynamicSoundCache.retain(hashes);
		EVENTS.values().removeIf(cached -> !hashes.contains(cached.hash()));
		int queued = 0;
		for (DynamicSound sound : next.values()) {
			if (sound.recipe().duration() <= PREWARM_SECONDS && !DynamicSoundCache.ready(sound.hash())) {
				DynamicSoundCache.pcm(sound);
				queued++;
			}
		}
		if (queued > 0) {
			LittleChemistry.LOGGER.info("Little Chemistry is pre-rendering {} of {} content sounds", queued, next.size());
		}
	}

	private static void logPlay(Identifier id, double x, double y, double z) {
		if (!DynamicSoundEvents.isDynamic(id)) return;
		int count = PLAY_LOGS.merge(id.getPath(), 1, Integer::sum);
		if (count <= 3 || Integer.bitCount(count) == 1) {
			DynamicSoundEvents.Resolved resolved = DynamicSoundEvents.resolve(id);
			LittleChemistry.LOGGER.info("Little Chemistry played sound {} \"{}\" at {} (play #{}{})", id.getPath(),
					resolved == null ? "?" : resolved.sound().subtitle(),
					String.format(Locale.ROOT, "%.1f %.1f %.1f", x, y, z), count,
					resolved != null && DynamicSoundCache.ready(resolved.sound().hash()) ? "" : ", rendering");
		}
	}
}
