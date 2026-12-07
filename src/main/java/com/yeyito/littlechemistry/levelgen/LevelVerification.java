package com.yeyito.littlechemistry.levelgen;

import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.dimension.DynamicRealmTerrain;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * {@code verify} and {@code preview} of a generated level before it is committed: loads the generator from the
 * freshly compiled classes ({@code self} as a stand-in block), then checks it generates without failing, identically
 * twice (a second instance on several threads in another order), within the time budget, covers its chunks, and
 * offers a standable arrival point near 0, 0.
 */
public final class LevelVerification {
	public static final long PREVIEW_SEED = 0x5EEDL;
	static final double AVERAGE_BUDGET_MILLIS = 25;
	static final double MAX_BUDGET_MILLIS = 400;
	private static final int[][] FAR = {{100, -100}, {-250, 375}, {1000, -3000}, {-5000, 7000}, {62_500, 62_500}, {-1, -1}};

	private LevelVerification() {
	}

	/** Whether this result opens a generated level. */
	public static boolean applies(@Nullable GeneratedContentSpec generated) {
		return generated != null && generated.dimension() != null && generated.dimension().terrain().generatedLevel();
	}

	static LevelBinding bind(GeneratedContentSpec generated, Map<String, byte[]> classFiles, long seed) {
		DynamicRealmTerrain terrain = generated.dimension().terrain();
		return LevelBinding.load("(verifying)", classFiles, terrain.generator(), seed, terrain.minY(), terrain.height(),
				LevelBlocks.verifying(generated, DynamicContentCatalog::find), LevelTemplates::piece);
	}

	/** Every problem with the level, or none. */
	public static List<String> validate(GeneratedContentSpec generated, Map<String, byte[]> classFiles) {
		if (!applies(generated)) return List.of();
		LevelGenerators.remember(generated.behaviorSource(), classFiles);
		List<String> problems = new ArrayList<>();
		LevelBinding first;
		LevelBinding second;
		try {
			first = bind(generated, classFiles, PREVIEW_SEED);
			second = bind(generated, classFiles, PREVIEW_SEED);
		} catch (RuntimeException | LevelBudget.Exceeded | LinkageError | StackOverflowError failure) {
			problems.add("Level generator: " + describe(failure));
			return problems;
		}
		List<int[]> chunks = new ArrayList<>();
		for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) chunks.add(new int[] {x, z});
		for (int[] far : FAR) chunks.add(far);
		long[] hashes = new long[chunks.size()];
		LevelCanvas[] canvases = new LevelCanvas[chunks.size()];
		for (int index = 0; index < chunks.size(); index++) {
			int[] chunk = chunks.get(index);
			try {
				canvases[index] = first.run(chunk[0], chunk[1], LevelBinding.CHUNK_NANOS);
				hashes[index] = hash(canvases[index]);
			} catch (RuntimeException | LevelBudget.Exceeded | StackOverflowError failure) {
				problems.add("Level generator failed on chunk (" + chunk[0] + ", " + chunk[1] + ") (blocks " + chunk[0] * 16 + ".."
						+ (chunk[0] * 16 + 15) + ", " + chunk[1] * 16 + ".." + (chunk[1] * 16 + 15) + "): " + describe(failure));
				if (problems.size() >= 3) return problems;
			}
		}
		if (!problems.isEmpty()) return problems;
		// The same chunks again from a second instance, several threads, reverse order: any difference is shared state.
		long[] again = new long[chunks.size()];
		long[] nanos = new long[chunks.size()];
		ExecutorService pool = Executors.newFixedThreadPool(3, runnable -> {
			Thread thread = new Thread(runnable, "Little Chemistry level verify");
			thread.setDaemon(true);
			return thread;
		});
		try {
			List<Future<?>> jobs = new ArrayList<>();
			for (int index = chunks.size() - 1; index >= 0; index--) {
				int at = index;
				jobs.add(pool.submit(() -> {
					long started = System.nanoTime();
					again[at] = hash(second.run(chunks.get(at)[0], chunks.get(at)[1], LevelBinding.CHUNK_NANOS));
					nanos[at] = System.nanoTime() - started;
				}));
			}
			for (Future<?> job : jobs) job.get();
		} catch (Exception failure) {
			Throwable cause = failure.getCause() == null ? failure : failure.getCause();
			problems.add("Level generator failed when run again on several threads: " + describe(cause) + " (a generator must be "
					+ "a pure function of the seed and position)");
			return problems;
		} finally {
			pool.shutdownNow();
		}
		for (int index = 0; index < chunks.size(); index++) {
			if (hashes[index] != again[index]) {
				int[] chunk = chunks.get(index);
				problems.add("Level generator is not deterministic: chunk (" + chunk[0] + ", " + chunk[1] + ") came out different the "
						+ "second time (on another thread, after other chunks). Generate from canvas.seed() and absolute coordinates "
						+ "only: no state kept between calls, no iteration order of HashMap/HashSet of objects without stable hashes, "
						+ "LevelMemo values never modified");
				break;
			}
		}
		double[] millis = Arrays.stream(nanos).mapToDouble(value -> value / 1e6).toArray();
		double average = Arrays.stream(millis).average().orElse(0);
		double max = Arrays.stream(millis).max().orElse(0);
		if (average > AVERAGE_BUDGET_MILLIS || max > MAX_BUDGET_MILLIS) {
			problems.add(String.format(Locale.ROOT, "Level generator is too slow: %.1f ms per chunk on average, %.1f ms at most "
					+ "(budget %.0f ms average, %.0f ms per chunk). Resolve blocks once per chunk, cache region layouts with LevelMemo, "
					+ "and avoid per-block searches over large areas", average, max, AVERAGE_BUDGET_MILLIS, MAX_BUDGET_MILLIS));
		}
		long written = 0;
		for (LevelCanvas canvas : canvases) written += canvas.written;
		if (written == 0) problems.add("Level generator writes no blocks in any of " + chunks.size() + " chunks it was tried on");
		problems.addAll(arrivals(first));
		return problems;
	}

	/** An arrival point within 8 chunks of 0, 0 that a player fits at (solid below, two free blocks). */
	static List<String> arrivals(LevelBinding binding) {
		BlockPos arrival = LevelArrivals.nearest(binding, 0, 0, null);
		if (arrival == null) {
			return List.of("Level has no arrival point within " + LevelArrivals.RADIUS_CHUNKS * 16 + " blocks of 0, 0: mark where "
					+ "travellers land with canvas.arrival(x, y, z, null) (feet position) in the chunks that hold such spots");
		}
		LevelCanvas canvas = binding.run(arrival.getX() >> 4, arrival.getZ() >> 4, LevelBinding.CHUNK_NANOS);
		boolean floor = blocks(canvas.get(arrival.getX(), arrival.getY() - 1, arrival.getZ()));
		boolean feet = !blocks(canvas.get(arrival.getX(), arrival.getY(), arrival.getZ()));
		boolean head = !blocks(canvas.get(arrival.getX(), arrival.getY() + 1, arrival.getZ()));
		if (floor && feet && head) return List.of();
		return List.of("Arrival point " + arrival.toShortString() + " is not standable: " + (floor ? "" : "nothing solid below; ")
				+ (feet ? "" : "the feet block is solid; ") + (head ? "" : "the head block is solid; ")
				+ "the arrival is the feet position (the floor is y - 1)");
	}

	private static boolean blocks(LevelBlock block) {
		return !block.isAir() && !block.state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
	}

	/** A hash of what a chunk holds that does not depend on palette id order. */
	static long hash(LevelCanvas canvas) {
		LevelPalette palette = canvas.binding().palette;
		// One snapshot: other threads may grow the palette between two reads (size, then all).
		LevelBlock[] all = palette.all();
		long[] stable = new long[all.length];
		for (int id = 0; id < all.length; id++) stable[id] = id == 0 ? 0 : (all[id].reference + "|" + all[id].state).hashCode() * 0x9E3779B97F4A7C15L + 1;
		long hash = 17;
		for (short id : canvas.blocks) hash = hash * 31 + (id < stable.length ? stable[id] : id);
		List<String> extras = new ArrayList<>();
		for (LevelMarker marker : canvas.markers) extras.add(marker.toString());
		for (LevelCanvas.Container container : canvas.containers) {
			extras.add(container.x() + "," + container.y() + "," + container.z() + "," + container.table() + ","
					+ (container.loot() == null ? "" : container.loot().entries));
		}
		extras.sort(Comparator.naturalOrder());
		return hash * 31 + extras.hashCode();
	}

	/** Preview sheets of a level result (none if it has no generated level). */
	public static List<String[]> preview(GeneratedContentSpec generated, java.nio.file.Path directory) throws java.io.IOException {
		if (!applies(generated)) return List.of();
		LevelBinding binding;
		try {
			binding = bind(generated, LevelGenerators.classFiles(generated.behaviorSource()), PREVIEW_SEED);
		} catch (RuntimeException | LevelBudget.Exceeded | LinkageError | StackOverflowError failure) {
			return List.<String[]>of(new String[] {null, "level map: the generator could not be loaded: " + describe(failure)});
		}
		BlockPos arrival = null;
		try {
			arrival = LevelArrivals.nearest(binding, 0, 0, null);
		} catch (RuntimeException ignored) {
			// The maps show the failure.
		}
		LevelPreview.Rendered rendered = LevelPreview.render(binding, arrival == null ? 0 : arrival.getX(),
				arrival == null ? 0 : arrival.getZ(), 128, directory, "level");
		List<String[]> sheets = new ArrayList<>(rendered.sheets());
		if (!sheets.isEmpty()) sheets.set(0, new String[] {sheets.get(0)[0], sheets.get(0)[1] + ". " + rendered.report()});
		return sheets;
	}

	static String describe(Throwable failure) {
		StringBuilder text = new StringBuilder(failure instanceof LevelBudget.Exceeded ? "time limit: " : "");
		text.append(failure.getClass().getSimpleName()).append(": ").append(failure.getMessage());
		int shown = 0;
		for (StackTraceElement frame : failure.getStackTrace()) {
			String type = frame.getClassName();
			if (type.startsWith("java.") || type.startsWith("jdk.") || type.startsWith("com.yeyito.littlechemistry.levelgen.LevelB")
					|| type.startsWith("com.yeyito.littlechemistry.levelgen.LevelVerification")) continue;
			text.append(shown == 0 ? " at " : " < ").append(type).append('.').append(frame.getMethodName())
					.append(frame.getLineNumber() > 0 ? ":" + frame.getLineNumber() : "");
			if (++shown >= 4) break;
		}
		if (failure.getCause() != null && failure.getCause() != failure) text.append(" (cause: ").append(failure.getCause()).append(')');
		return text.toString();
	}
}
