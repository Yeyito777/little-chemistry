package com.yeyito.littlechemistry.levelgen;

import com.yeyito.littlechemistry.behavior.CompiledBehaviorCache;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.dimension.DynamicRealmTerrain;
import com.yeyito.littlechemistry.dimension.RealmArrival;
import com.yeyito.littlechemistry.live.FeatureFailures;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Runtime of generated levels: one {@link Handle} per realm follows the realm's current behavior source (a repaired
 * generator takes over for chunks generated after the fix), runs chunks under the time limit, falls back to a safe
 * floor when the generator throws or runs long, and reports such failures (and sustained slowness) for repair.
 */
public final class LevelGenerators {
	static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/levelgen");
	/** After this many failing chunks a binding stops running and every chunk gets the fallback floor. */
	static final int BREAK_AFTER = 3;
	static final double SLOW_AVERAGE_MILLIS = 25;
	private static final Map<String, Handle> HANDLES = new ConcurrentHashMap<>();
	private static final Map<String, Map<String, byte[]>> RECENT_CLASSES = java.util.Collections.synchronizedMap(
			new LinkedHashMap<>(16, 0.75F, true) {
				@Override
				protected boolean removeEldestEntry(Map.Entry<String, Map<String, byte[]>> eldest) {
					return size() > 8;
				}
			});

	private LevelGenerators() {
	}

	public static void register() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, LevelHost.id("level"), LevelChunkGenerator.CODEC);
		Registry.register(BuiltInRegistries.BIOME_SOURCE, LevelHost.id("level"), LevelBiomeSource.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(LevelSpawns::tick);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STARTING.register(LevelHost::server);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			LevelHost.server(null);
			HANDLES.clear();
			LevelMemo.clear();
		});
		RealmArrival.registerPoints(LevelArrivals::pointsFor);
		LevelCommands.register();
	}

	/** Compiled classes verify just produced, so committing does not compile again. */
	public static void remember(String source, Map<String, byte[]> classFiles) {
		RECENT_CLASSES.put(source, Map.copyOf(classFiles));
	}

	static Map<String, byte[]> classFiles(String source) {
		Map<String, byte[]> recent = RECENT_CLASSES.get(source);
		if (recent != null) return recent;
		CompiledBehaviorCache cache = null;
		try {
			cache = CompiledBehaviorCache.forServer();
		} catch (RuntimeException | LinkageError noLoader) {
			// Tests and tools: compile directly.
		}
		Map<String, byte[]> classFiles = cache != null ? cache.compile(source).classFiles()
				: DynamicBehaviorCompiler.compile(source).classFiles();
		remember(source, classFiles);
		return classFiles;
	}

	/** The handle of a realm (created on first use with these parameters). */
	static Handle handle(String realm, long seed, int minY, int height, String platform) {
		return HANDLES.compute(realm, (key, existing) -> existing != null && existing.seed == seed && existing.minY == minY
				&& existing.height == height ? existing : new Handle(realm, seed, minY, height, platform));
	}

	static @Nullable Handle existing(String realm) {
		return HANDLES.get(realm);
	}

	/** One realm's generator as its definition changes. */
	static final class Handle {
		final String realm;
		final long seed;
		final int minY;
		final int height;
		final String platform;
		private volatile @Nullable DynamicContentDefinition definition;
		private volatile @Nullable LevelBinding binding;
		private volatile @Nullable String failedSource;
		private volatile boolean broken;
		private volatile boolean slowReported;
		private volatile @Nullable LevelBlock floor;

		Handle(String realm, long seed, int minY, int height, String platform) {
			this.realm = realm;
			this.seed = seed;
			this.minY = minY;
			this.height = height;
			this.platform = platform;
		}

		/** The binding for the realm's current definition, (re)loading it when the source changed; null if unusable. */
		@Nullable LevelBinding current() {
			DynamicContentDefinition now = DynamicContentCatalog.find(realm);
			if (now == null || now == definition) return binding;
			synchronized (this) {
				if (now == definition) return binding;
				DynamicRealmTerrain terrain = now.dimension() == null ? null : now.dimension().terrain();
				if (terrain == null || !terrain.generatedLevel()) return binding;
				LevelBinding bound = binding;
				String source = now.behaviorSource();
				if (bound != null && source.equals(boundSource) && terrain.generator().equals(bound.generatorName)) {
					definition = now;
					return bound;
				}
				if (source.equals(failedSource)) {
					definition = now;
					return bound;
				}
				try {
					LevelBinding loaded = LevelBinding.load(realm, classFiles(source), terrain.generator(), seed, minY, height,
							LevelBlocks.runtime(now, DynamicContentCatalog::find), LevelTemplates::piece);
					LevelMemo.clear();
					binding = loaded;
					boundSource = source;
					broken = false;
					slowReported = false;
					floor = null;
					LOGGER.info("Level generator {} of realm {} is loaded (setup {} ms, {} pieces)", terrain.generator(), realm,
							loaded.stats.setupNanos / 1_000_000, loaded.pieces.size());
				} catch (RuntimeException | LevelBudget.Exceeded | LinkageError | StackOverflowError failure) {
					failedSource = source;
					LOGGER.warn("Level generator of realm {} could not be loaded: {}", realm, failure.toString());
					FeatureFailures.report(realm, "loading its level generator " + terrain.generator()
							+ " (constructor or setup)", failure);
				}
				definition = now;
				return binding;
			}
		}

		private volatile @Nullable String boundSource;

		/** Chunk (chunkX, chunkZ): the generator's canvas, a fallback floor, or null when no binding exists. */
		@Nullable LevelCanvas generate(int chunkX, int chunkZ) {
			LevelBinding bound = current();
			if (bound == null) return null;
			if (broken) {
				bound.stats.fallbacks.incrementAndGet();
				return bound.fallback(chunkX, chunkZ, floor(bound));
			}
			try {
				LevelCanvas canvas = bound.run(chunkX, chunkZ, LevelBinding.CHUNK_NANOS);
				bound.rememberMarkers(chunkX, chunkZ, canvas.markers);
				watchSpeed(bound);
				return canvas;
			} catch (OutOfMemoryError fatal) {
				throw fatal;
			} catch (Throwable failure) {
				int failures = bound.stats.failures.incrementAndGet();
				bound.stats.fallbacks.incrementAndGet();
				if (failures >= BREAK_AFTER) {
					broken = true;
					LOGGER.warn("Level generator of realm {} failed {} chunks; later chunks get a plain floor until it is repaired",
							realm, failures);
				}
				LOGGER.warn("Level generator of realm {} failed chunk {}, {}: {}", realm, chunkX, chunkZ, failure.toString());
				FeatureFailures.report(realm, "generating chunk (" + chunkX + ", " + chunkZ + ") of its level with "
						+ bound.generatorName + " (the chunk got a plain fallback floor)", failure);
				return bound.fallback(chunkX, chunkZ, floor(bound));
			}
		}

		private void watchSpeed(LevelBinding bound) {
			if (slowReported) return;
			long chunks = bound.stats.chunks.get();
			if (chunks < 64 || bound.stats.averageMillis() <= SLOW_AVERAGE_MILLIS) return;
			slowReported = true;
			FeatureFailures.report(realm, "generating its level (too slow, not broken)", new IllegalStateException(
					"Level generator " + bound.generatorName + " is too slow: " + bound.stats.describe() + ". Keep chunks under "
							+ "about " + (int) SLOW_AVERAGE_MILLIS + " ms on average: resolve blocks once per chunk, cache "
							+ "region layouts with LevelMemo, avoid per-block searches over large areas."));
		}

		private @Nullable LevelBlock floor(LevelBinding bound) {
			LevelBlock known = floor;
			if (known != null) return known;
			try {
				known = bound.palette.intern(platform);
			} catch (RuntimeException unresolved) {
				known = bound.palette.intern("minecraft:stone");
			}
			floor = known;
			return known;
		}

		int biome(int x, int y, int z) {
			LevelBinding bound = binding;
			if (bound == null || broken) bound = current();
			return bound == null || broken ? -1 : bound.biome(x, y, z);
		}

		@Nullable LevelStats stats() {
			LevelBinding bound = binding;
			return bound == null ? null : bound.stats;
		}
	}
}
