package com.yeyito.littlechemistry.sound;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Server-tracked sustained sounds: loops a behavior keeps alive by calling {@code DynamicSounds.loop} (at least once a
 * second; they stop by themselves otherwise, so a removed block, a paused machine, or a server restart can never
 * leave one playing) and jukebox songs. Each is sent to the players within its range as they come and go, and stops
 * when its entity, block, or content disappears. Cost: one map walk per tick and a distance check per loop and player
 * every 10 ticks.
 */
public final class DynamicSoundLoops {
	/** A loop not refreshed for this many ticks stops. */
	static final int HOLD_TICKS = 30;
	static final int MAX_LOOPS_PER_LEVEL = 512;
	private static final Map<Key, Loop> LOOPS = new HashMap<>();
	private static int nextId = 1;
	private static long warnedFullAt = Long.MIN_VALUE;

	private DynamicSoundLoops() {
	}

	record Key(ServerLevel level, @Nullable UUID entity, @Nullable BlockPos pos, String content, String sound) {
	}

	private static final class Loop {
		final int id = nextId++;
		final Key key;
		final DynamicSoundEvents.Resolved resolved;
		final boolean looping;
		final @Nullable Entity entity;
		final Set<UUID> listeners = new HashSet<>();
		float volume;
		float pitch;
		float sentVolume;
		float sentPitch;
		long refreshed;
		long ends;

		Loop(Key key, DynamicSoundEvents.Resolved resolved, boolean looping, @Nullable Entity entity, float volume,
				float pitch, long now) {
			this.key = key;
			this.resolved = resolved;
			this.looping = looping;
			this.entity = entity;
			this.volume = volume;
			this.pitch = pitch;
			this.sentVolume = volume;
			this.sentPitch = pitch;
			this.refreshed = now;
			this.ends = looping ? Long.MAX_VALUE
					: now + (long) Math.ceil(resolved.sound().recipe().duration() / Math.max(0.5F, pitch) * 20) + 10;
		}

		Vec3 position() {
			return entity != null ? entity.position() : Vec3.atCenterOf(Objects.requireNonNull(key.pos()));
		}
	}

	static synchronized void loop(ServerLevel level, @Nullable Entity entity, @Nullable BlockPos pos,
			DynamicSoundEvents.Resolved resolved, float volume, float pitch) {
		Key key = new Key(level, entity == null ? null : entity.getUUID(), pos == null ? null : pos.immutable(),
				resolved.definition().name(), resolved.sound().id());
		long now = level.getGameTime();
		Loop existing = LOOPS.get(key);
		if (existing != null && existing.resolved.sound().hash().equals(resolved.sound().hash())) {
			existing.volume = volume;
			existing.pitch = pitch;
			existing.refreshed = now;
			return;
		}
		if (existing != null) stop(existing);
		if (countIn(level) >= MAX_LOOPS_PER_LEVEL) {
			if (now - warnedFullAt > 1200) {
				warnedFullAt = now;
				LittleChemistry.LOGGER.warn("Little Chemistry: {} sound loops are playing in {}; ignoring more",
						MAX_LOOPS_PER_LEVEL, level.dimension().identifier());
			}
			return;
		}
		Loop loop = new Loop(key, resolved, true, entity, volume, pitch, now);
		LOOPS.put(key, loop);
		updateListeners(loop, true);
	}

	static synchronized void stopLoop(ServerLevel level, @Nullable Entity entity, @Nullable BlockPos pos,
			String content, String sound) {
		Loop loop = LOOPS.remove(new Key(level, entity == null ? null : entity.getUUID(),
				pos == null ? null : pos.immutable(), content, sound));
		if (loop != null) stop(loop);
	}

	/** Plays a content's song from a jukebox at {@code pos} to everyone in range now; stops if the disc leaves. */
	public static synchronized void startJukebox(ServerLevel level, BlockPos pos, DynamicSoundEvents.Resolved resolved) {
		Key key = new Key(level, null, pos.immutable(), "#jukebox", "song");
		Loop previous = LOOPS.remove(key);
		if (previous != null) stop(previous);
		Loop loop = new Loop(key, resolved, false, null, 1.0F, 1.0F, level.getGameTime());
		LOOPS.put(key, loop);
		updateListeners(loop, true);
		LittleChemistry.LOGGER.info("Little Chemistry jukebox at {} plays {}/{} ({} s) for {} players",
				pos.toShortString(), resolved.definition().name(), resolved.sound().id(),
				String.format(java.util.Locale.ROOT, "%.1f", resolved.sound().recipe().duration()), loop.listeners.size());
	}

	public static synchronized void stopJukebox(ServerLevel level, BlockPos pos) {
		Loop loop = LOOPS.remove(new Key(level, null, pos.immutable(), "#jukebox", "song"));
		if (loop != null) stop(loop);
	}

	private static int countIn(ServerLevel level) {
		int count = 0;
		for (Key key : LOOPS.keySet()) if (key.level() == level) count++;
		return count;
	}

	public static synchronized void tick(MinecraftServer server) {
		if (LOOPS.isEmpty()) return;
		Iterator<Loop> iterator = LOOPS.values().iterator();
		while (iterator.hasNext()) {
			Loop loop = iterator.next();
			ServerLevel level = loop.key.level();
			long now = level.getGameTime();
			if (level.getServer() != server || !alive(loop, now)) {
				iterator.remove();
				stop(loop);
				continue;
			}
			if (Math.floorMod(now + loop.id, 10) == 0) updateListeners(loop, false);
			if (loop.looping && (Math.abs(loop.volume - loop.sentVolume) > 0.02F
					|| Math.abs(loop.pitch - loop.sentPitch) > 0.01F) && Math.floorMod(now, 2) == 0) {
				loop.sentVolume = loop.volume;
				loop.sentPitch = loop.pitch;
				DynamicSoundLoopPayload update = new DynamicSoundLoopPayload(DynamicSoundLoopPayload.UPDATE, loop.id,
						loop.resolved.id(), 0, loop.volume, loop.pitch, -1, 0, 0, 0, true);
				for (UUID listener : loop.listeners) {
					ServerPlayer player = server.getPlayerList().getPlayer(listener);
					if (player != null) ServerPlayNetworking.send(player, update);
				}
			}
		}
	}

	private static boolean alive(Loop loop, long now) {
		ServerLevel level = loop.key.level();
		if (loop.looping && now - loop.refreshed > HOLD_TICKS) return false;
		if (!loop.looping && now > loop.ends) return false;
		if (DynamicContentCatalog.find(loop.resolved.definition().name()) == null) return false;
		if (loop.entity != null) return !loop.entity.isRemoved() && loop.entity.level() == level;
		BlockPos pos = loop.key.pos();
		if (pos == null || !level.isLoaded(pos)) return false;
		if (loop.key.content().equals("#jukebox")) {
			if (!(level.getBlockEntity(pos) instanceof JukeboxBlockEntity jukebox)) return false;
			var definition = DynamicContentObjects.definition(jukebox.getTheItem());
			return definition != null && definition.name().equals(loop.resolved.definition().name());
		}
		return true;
	}

	private static void updateListeners(Loop loop, boolean starting) {
		ServerLevel level = loop.key.level();
		Vec3 position = loop.position();
		double range = loop.resolved.sound().range() * Math.max(1.0F, loop.looping ? loop.volume : 1.0F) + 8;
		double rangeSquared = range * range;
		Set<UUID> present = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			boolean inRange = player.position().distanceToSqr(position) <= rangeSquared;
			if (!inRange) continue;
			present.add(player.getUUID());
			// A song is heard by whoever was near when it started, like vanilla jukeboxes; loops follow players.
			if (!loop.listeners.contains(player.getUUID()) && (loop.looping || starting)) {
				loop.listeners.add(player.getUUID());
				ServerPlayNetworking.send(player, start(loop));
			}
		}
		if (!loop.looping) return;
		Iterator<UUID> iterator = loop.listeners.iterator();
		while (iterator.hasNext()) {
			UUID listener = iterator.next();
			if (present.contains(listener)) continue;
			iterator.remove();
			ServerPlayer player = level.getServer().getPlayerList().getPlayer(listener);
			if (player != null) ServerPlayNetworking.send(player, DynamicSoundLoopPayload.stop(loop.id));
		}
	}

	private static DynamicSoundLoopPayload start(Loop loop) {
		Vec3 position = loop.position();
		return new DynamicSoundLoopPayload(DynamicSoundLoopPayload.START, loop.id, loop.resolved.id(),
				loop.resolved.source().ordinal(), loop.volume, loop.pitch,
				loop.entity == null ? -1 : loop.entity.getId(), position.x, position.y, position.z, loop.looping);
	}

	private static void stop(Loop loop) {
		MinecraftServer server = loop.key.level().getServer();
		DynamicSoundLoopPayload stop = DynamicSoundLoopPayload.stop(loop.id);
		for (UUID listener : loop.listeners) {
			ServerPlayer player = server.getPlayerList().getPlayer(listener);
			if (player != null) ServerPlayNetworking.send(player, stop);
		}
		loop.listeners.clear();
	}

	public static synchronized void clear() {
		LOOPS.clear();
	}

	/** Loops currently tracked (for {@code /littlechemistry} diagnostics and tests). */
	public static synchronized int size() {
		return LOOPS.size();
	}
}
