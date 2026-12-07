package com.yeyito.littlechemistry.levelgen;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEntitySpawner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spawn markers become entities at the chunk's spawn step: vanilla mobs straight into the generation region, generated
 * entities on the server thread once their chunk is loaded.
 */
final class LevelSpawns {
	private static final Map<String, Map<Long, List<LevelMarker>>> PENDING = new ConcurrentHashMap<>();
	private static final ArrayDeque<Queued> QUEUE = new ArrayDeque<>();

	private record Queued(ServerLevel level, String realm, LevelMarker marker, int attempts) {
	}

	private LevelSpawns() {
	}

	static void pending(LevelGenerators.Handle handle, int chunkX, int chunkZ, List<LevelMarker> markers) {
		List<LevelMarker> spawns = new ArrayList<>();
		for (LevelMarker marker : markers) if (marker.kind().equals(LevelMarker.SPAWN)) spawns.add(marker);
		if (spawns.isEmpty()) return;
		Map<Long, List<LevelMarker>> byChunk = PENDING.computeIfAbsent(handle.realm, ignored -> new ConcurrentHashMap<>());
		if (byChunk.size() > 16384) byChunk.clear();
		byChunk.put(((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL), spawns);
	}

	static void spawn(LevelGenerators.Handle handle, WorldGenRegion region) {
		int chunkX = region.getCenter().x(), chunkZ = region.getCenter().z();
		Map<Long, List<LevelMarker>> byChunk = PENDING.get(handle.realm);
		List<LevelMarker> spawns = byChunk == null ? null : byChunk.remove(((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL));
		if (spawns == null) return;
		for (LevelMarker marker : spawns) {
			String id = marker.value();
			try {
				if (id.equals("self") || id.startsWith("content:")) {
					synchronized (QUEUE) {
						QUEUE.add(new Queued(region.getLevel(), handle.realm, marker, 0));
					}
					continue;
				}
				Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.tryParse(id));
				if (type.isEmpty()) {
					LevelGenerators.LOGGER.warn("Level {}: spawn marker names unknown entity {}", handle.realm, id);
					continue;
				}
				Entity entity = type.get().create(region.getLevel(), EntitySpawnReason.CHUNK_GENERATION);
				if (entity == null) continue;
				entity.snapTo(marker.x() + 0.5, marker.y(), marker.z() + 0.5, (float) (LevelNoise.random(0, 7, marker.x(), marker.z()) * 360), 0);
				if (entity instanceof Mob mob) {
					mob.finalizeSpawn(region, region.getCurrentDifficultyAt(BlockPos.containing(marker.x(), marker.y(), marker.z())),
							EntitySpawnReason.CHUNK_GENERATION, null);
					mob.setPersistenceRequired();
				}
				region.addFreshEntity(entity);
			} catch (RuntimeException failure) {
				LevelGenerators.LOGGER.warn("Level {}: could not spawn {} at {}, {}, {}: {}", handle.realm, id, marker.x(), marker.y(),
						marker.z(), failure.toString());
			}
		}
	}

	/** Server thread: generated entities whose chunks are loaded. */
	static void tick(MinecraftServer server) {
		List<Queued> ready = new ArrayList<>();
		synchronized (QUEUE) {
			if (QUEUE.isEmpty()) return;
			for (int count = QUEUE.size(); count > 0; count--) ready.add(QUEUE.poll());
		}
		for (Queued queued : ready) {
			LevelMarker marker = queued.marker();
			BlockPos position = BlockPos.containing(marker.x(), marker.y(), marker.z());
			if (!queued.level().isLoaded(position)) {
				if (queued.attempts() < 600) {
					synchronized (QUEUE) {
						QUEUE.add(new Queued(queued.level(), queued.realm(), marker, queued.attempts() + 1));
					}
				}
				continue;
			}
			String id = marker.value();
			DynamicContentDefinition definition = DynamicContentCatalog.find(id.equals("self") ? queued.realm()
					: id.substring("content:".length()));
			if (definition == null) continue;
			try {
				DynamicEntitySpawner.spawn(queued.level(), definition, new Vec3(marker.x() + 0.5, marker.y(), marker.z() + 0.5),
						(float) (LevelNoise.random(0, 7, marker.x(), marker.z()) * 360), null, EntitySpawnReason.CHUNK_GENERATION);
			} catch (RuntimeException failure) {
				LevelGenerators.LOGGER.warn("Level {}: could not spawn {}: {}", queued.realm(), id, failure.toString());
			}
		}
	}
}
