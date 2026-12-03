package com.yeyito.littlechemistry.space;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.network.SpacePlanetPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Builds the planet's surface from the overworld's real biomes around spawn, once per world, off the server thread,
 * and sends it to every client. The map covers {@link #WIDTH}x{@link #HEIGHT} samples {@link #SPACING} blocks apart
 * (about 33k by 16k blocks), wrapped around the planet as an equirectangular texture.
 */
public final class PlanetMap {
	public static final int WIDTH = 512;
	public static final int HEIGHT = 256;
	public static final int SPACING = 64;
	/** Columns at the east edge that blend into the area just west of the map so the planet has no seam. */
	static final int SEAM = WIDTH / 6;
	/** Sampling height: above most terrain, so the climate depth picks surface biomes rather than cave biomes. */
	private static final int SAMPLE_Y = 200;
	/** Fewer distinct biomes than this (superflat, single biome) gives no map. */
	private static final int MIN_BIOMES = 3;

	private static volatile PlanetMapData map;
	private static volatile byte[] encoded;
	private static MinecraftServer activeServer;
	private static ExecutorService executor;

	private PlanetMap() {
	}

	public static synchronized void start(MinecraftServer server) {
		activeServer = server;
		map = null;
		encoded = null;
		Path file = server.getWorldPath(LevelResource.ROOT).resolve("little-chemistry").resolve("planet-map.bin");
		executor = Executors.newSingleThreadExecutor(runnable -> {
			Thread thread = new Thread(runnable, "Little Chemistry planet map");
			thread.setDaemon(true);
			thread.setPriority(Thread.MIN_PRIORITY);
			return thread;
		});
		executor.execute(() -> {
			try {
				PlanetMapData loaded = null;
				if (Files.isRegularFile(file)) {
					try {
						loaded = PlanetMapData.decode(Files.readAllBytes(file));
					} catch (IOException unreadable) {
						LittleChemistry.LOGGER.warn("Rebuilding the unreadable planet map {}", file, unreadable);
					}
				}
				if (loaded == null) {
					long started = System.nanoTime();
					loaded = sample(server);
					Files.createDirectories(file.getParent());
					Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
					Files.write(temporary, loaded.encode());
					Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
					LittleChemistry.LOGGER.info("Built the planet map from {} biome samples in {} ms",
							WIDTH * HEIGHT + SEAM * HEIGHT, (System.nanoTime() - started) / 1_000_000);
				}
				if (loaded.palette().length < MIN_BIOMES) {
					// A flat or single-biome world would be a featureless ball; clients keep the generic planet.
					LittleChemistry.LOGGER.info("This world has too few biomes for a planet map; using the generic planet");
					return;
				}
				PlanetMapData ready = loaded;
				server.execute(() -> publish(server, ready));
			} catch (Throwable failure) {
				LittleChemistry.LOGGER.error("Could not build the planet map; space will show a generic planet", failure);
			}
		});
	}

	public static synchronized void stop(MinecraftServer server) {
		if (activeServer != server) return;
		if (executor != null) executor.shutdownNow();
		executor = null;
		activeServer = null;
		map = null;
		encoded = null;
	}

	private static void publish(MinecraftServer server, PlanetMapData ready) {
		if (activeServer != server) return;
		map = ready;
		encoded = ready.encode();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) sendTo(player);
	}

	public static void sendTo(ServerPlayer player) {
		byte[] bytes = encoded;
		if (bytes != null && ServerPlayNetworking.canSend(player, SpacePlanetPayload.TYPE)) {
			ServerPlayNetworking.send(player, new SpacePlanetPayload(bytes));
		}
	}

	public static PlanetMapData current() {
		return map;
	}

	private static PlanetMapData sample(MinecraftServer server) throws Exception {
		ServerLevel overworld = server.overworld();
		BlockPos spawn = server.getRespawnData().pos();
		var source = overworld.getChunkSource().getGenerator().getBiomeSource();
		var randomState = overworld.getChunkSource().randomState();
		int columns = WIDTH + SEAM;
		Holder<Biome>[] samples = sampleGrid(spawn, columns, () -> source.createUncachedResolver(randomState));

		Map<Holder<Biome>, Integer> paletteIndex = new IdentityHashMap<>();
		int[] palette = new int[256];
		byte[] indices = new byte[WIDTH * HEIGHT];
		for (int z = 0; z < HEIGHT; z++) {
			for (int x = 0; x < WIDTH; x++) {
				int column = x;
				if (x >= WIDTH - SEAM && seamPicksWrapped(x, z)) column = WIDTH + (x - (WIDTH - SEAM));
				Holder<Biome> biome = samples[z * columns + column];
				Integer index = paletteIndex.get(biome);
				if (index == null) {
					index = paletteIndex.size();
					if (index >= 256) index = 255;
					else {
						paletteIndex.put(biome, index);
						palette[index] = colorOf(biome);
					}
				}
				indices[z * WIDTH + x] = (byte) (int) index;
			}
		}
		int[] trimmed = new int[Math.max(1, paletteIndex.size())];
		System.arraycopy(palette, 0, trimmed, 0, trimmed.length);
		return new PlanetMapData(WIDTH, HEIGHT, trimmed, indices);
	}

	/**
	 * Samples {@code columns} columns: the first {@link #WIDTH} span the map east from its west edge, and the extra
	 * {@link #SEAM} columns are the strip just west of the map, which the east edge fades into so the wrap is seamless.
	 */
	@SuppressWarnings("unchecked")
	private static Holder<Biome>[] sampleGrid(BlockPos spawn, int columns,
			java.util.function.Supplier<BiomeResolver> resolvers) throws Exception {
		Holder<Biome>[] samples = new Holder[columns * HEIGHT];
		int threads = Math.clamp(Runtime.getRuntime().availableProcessors() / 4, 1, 3);
		ExecutorService pool = Executors.newFixedThreadPool(threads, runnable -> {
			Thread thread = new Thread(runnable, "Little Chemistry planet sampler");
			thread.setDaemon(true);
			thread.setPriority(Thread.MIN_PRIORITY);
			return thread;
		});
		try {
			AtomicInteger nextRow = new AtomicInteger();
			int westEdge = spawn.getX() - WIDTH / 2 * SPACING;
			int northEdge = spawn.getZ() - HEIGHT / 2 * SPACING;
			int quartY = QuartPos.fromBlock(SAMPLE_Y);
			Future<?>[] work = new Future[threads];
			for (int t = 0; t < threads; t++) {
				work[t] = pool.submit(() -> {
					BiomeResolver resolver = resolvers.get();
					for (int z = nextRow.getAndIncrement(); z < HEIGHT; z = nextRow.getAndIncrement()) {
						if (Thread.currentThread().isInterrupted()) return;
						int quartZ = QuartPos.fromBlock(northEdge + z * SPACING);
						for (int column = 0; column < columns; column++) {
							int x = column < WIDTH ? column : column - WIDTH - SEAM;
							int quartX = QuartPos.fromBlock(westEdge + x * SPACING);
							samples[z * columns + column] = resolver.getNoiseBiome(quartX, quartY, quartZ);
						}
					}
				});
			}
			for (Future<?> future : work) future.get();
		} finally {
			pool.shutdownNow();
		}
		return samples;
	}

	/**
	 * Whether map column {@code x} in the seam band shows the wrapped strip instead of its own sample. A smooth noise
	 * threshold (not per-pixel dither) makes the hand-over look like natural coastlines rather than static.
	 */
	static boolean seamPicksWrapped(int x, int z) {
		double weight = (x - (WIDTH - SEAM) + 0.5) / SEAM;
		double noise = 0.5 * valueNoise(x / 9.0, z / 9.0) + 0.3 * valueNoise(x / 4.0 + 17.3, z / 4.0 - 4.1)
				+ 0.2 * valueNoise(x / 2.0 - 7.7, z / 2.0 + 2.9);
		return weight > 0.15 + 0.7 * noise;
	}

	private static double valueNoise(double x, double y) {
		int x0 = (int) Math.floor(x);
		int y0 = (int) Math.floor(y);
		double fx = x - x0;
		double fy = y - y0;
		double sx = fx * fx * (3 - 2 * fx);
		double sy = fy * fy * (3 - 2 * fy);
		double a = hash(x0, y0);
		double b = hash(x0 + 1, y0);
		double c = hash(x0, y0 + 1);
		double d = hash(x0 + 1, y0 + 1);
		return (a + (b - a) * sx) + ((c + (d - c) * sx) - (a + (b - a) * sx)) * sy;
	}

	private static double hash(int x, int y) {
		long h = x * 374761393L + y * 668265263L;
		h = (h ^ (h >>> 13)) * 1274126177L;
		h ^= h >>> 16;
		return (h & 0xFFFFFF) / (double) 0xFFFFFF;
	}

	private static int colorOf(Holder<Biome> biome) {
		String path = biome.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
		Biome value = biome.value();
		return PlanetPalette.color(path, biome.is(BiomeTags.IS_OCEAN), biome.is(BiomeTags.IS_RIVER),
				value.getBaseTemperature(), value.getWaterColor());
	}
}
