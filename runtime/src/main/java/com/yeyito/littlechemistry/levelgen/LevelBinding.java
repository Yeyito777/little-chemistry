package com.yeyito.littlechemistry.levelgen;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * One loaded generator for one realm, seed, and behavior source: its instance (after {@code setup}), palette, pieces,
 * and timing. {@link #run} produces a chunk's canvas within the time limit or throws; the runtime side
 * ({@link LevelGenerators}) decides what a failure means.
 */
final class LevelBinding {
	static final long SETUP_NANOS = 10_000_000_000L;
	static final long CHUNK_NANOS = 2_000_000_000L;
	static final long BIOME_NANOS = 50_000_000L;

	final String name;
	final String generatorName;
	final long seed;
	final int minY;
	final int height;
	final LevelGenerator generator;
	final LevelPalette palette;
	final Map<String, LevelPieces.Frozen> pieces;
	final LevelStats stats = new LevelStats();
	private final Map<Long, List<LevelMarker>> markerCache = new ConcurrentHashMap<>();

	LevelBinding(String name, String generatorName, LevelGenerator generator, long seed, int minY, int height,
			LevelPalette.Resolver resolver, Function<String, LevelPiece> templates) {
		this.name = name;
		this.generatorName = generatorName;
		this.generator = generator;
		this.seed = seed;
		this.minY = minY;
		this.height = height;
		this.palette = new LevelPalette(resolver);
		Map<String, LevelPieces.Frozen> registered = new HashMap<>();
		LevelSetup setup = new LevelSetup(seed, minY, minY + height - 1, palette, registered, templates);
		long started = System.nanoTime();
		LevelBudget.within(SETUP_NANOS, () -> generator.setup(setup));
		stats.setupNanos = System.nanoTime() - started;
		this.pieces = Map.copyOf(registered);
	}

	/** Loads {@code generatorName} from compiled classes and binds it. */
	static LevelBinding load(String name, Map<String, byte[]> classFiles, String generatorName, long seed, int minY, int height,
			LevelPalette.Resolver resolver, Function<String, LevelPiece> templates) {
		LevelClasses.Loaded loaded = LevelClasses.load(classFiles, generatorName);
		LevelGenerator[] instance = new LevelGenerator[1];
		LevelBudget.within(SETUP_NANOS, () -> instance[0] = loaded.instantiate());
		return new LevelBinding(name, generatorName, instance[0], seed, minY, height, resolver, templates);
	}

	LevelPieces.Frozen piece(String id) {
		LevelPieces.Frozen piece = pieces.get(id);
		if (piece == null) {
			List<String> known = new ArrayList<>(pieces.keySet());
			Collections.sort(known);
			throw new IllegalArgumentException("No piece " + id + " was registered in setup" + (known.isEmpty() ? ""
					: " (pieces: " + String.join(", ", known) + ")"));
		}
		return piece;
	}

	/** Generates chunk (chunkX, chunkZ) within {@code nanos}; throws what the generator threw. Records timing. */
	LevelCanvas run(int chunkX, int chunkZ, long nanos) {
		LevelCanvas canvas = new LevelCanvas(this, chunkX, chunkZ);
		long started = System.nanoTime();
		LevelBudget.within(nanos, () -> generator.generate(canvas));
		stats.chunk(System.nanoTime() - started);
		return canvas;
	}

	/** The generator's biome index at a block, or -1 (also when it fails or runs long). */
	int biome(int x, int y, int z) {
		int[] result = {-1};
		try {
			LevelBudget.within(BIOME_NANOS, () -> result[0] = generator.biome(seed, x, y, z));
		} catch (RuntimeException | LevelBudget.Exceeded | StackOverflowError failure) {
			stats.biomeFailures.incrementAndGet();
			return -1;
		}
		return result[0];
	}

	/** Markers of a chunk, recomputed without touching the world (cached); empty if the generator fails there. */
	List<LevelMarker> markers(int chunkX, int chunkZ) {
		long key = ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
		List<LevelMarker> known = markerCache.get(key);
		if (known != null) return known;
		List<LevelMarker> markers;
		try {
			markers = List.copyOf(run(chunkX, chunkZ, CHUNK_NANOS).markers);
		} catch (RuntimeException | LevelBudget.Exceeded | StackOverflowError failure) {
			markers = List.of();
		}
		if (markerCache.size() > 8192) markerCache.clear();
		markerCache.put(key, markers);
		return markers;
	}

	void rememberMarkers(int chunkX, int chunkZ, List<LevelMarker> markers) {
		if (markerCache.size() > 8192) markerCache.clear();
		markerCache.put(((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL), List.copyOf(markers));
	}

	/** The fallback chunk: a floor of {@code floor} at the level's bottom so nobody falls out. */
	LevelCanvas fallback(int chunkX, int chunkZ, @Nullable LevelBlock floor) {
		LevelCanvas canvas = new LevelCanvas(this, chunkX, chunkZ);
		if (floor != null) canvas.layer(minY, floor);
		return canvas;
	}
}
