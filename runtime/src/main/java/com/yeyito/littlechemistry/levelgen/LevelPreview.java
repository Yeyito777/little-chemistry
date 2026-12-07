package com.yeyito.littlechemistry.levelgen;

import com.yeyito.littlechemistry.ai.preview.PreviewImage;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Headless pictures of a generated level: a top-down plan cut just above the main walking floor (walls, floors, lit
 * spots, markers), a top-down view of the uppermost blocks, vertical slices through the centre, and a close-up around
 * the nearest arrival. Generates the chunks itself (in parallel), so it needs no world.
 */
public final class LevelPreview {
	static final int ARRIVAL = 0xFF30E050;
	static final int SPAWN = 0xFFE03030;
	static final int CONTAINER = 0xFFE0B020;
	static final int MARKER = 0xFF30D0E0;
	static final int FAILED = 0xFFFF00FF;

	private LevelPreview() {
	}

	/** Chunks of an area, generated once. */
	static final class Area {
		final LevelBinding binding;
		final int chunkX0, chunkZ0, chunks;
		final LevelCanvas[] canvases;
		final String[] failures;
		final int floorY;

		Area(LevelBinding binding, int centerX, int centerZ, int radius) {
			this.binding = binding;
			this.chunkX0 = (centerX - radius) >> 4;
			this.chunkZ0 = (centerZ - radius) >> 4;
			this.chunks = ((centerX + radius) >> 4) - chunkX0 + 1;
			this.canvases = new LevelCanvas[chunks * chunks];
			this.failures = new String[chunks * chunks];
			ExecutorService pool = Executors.newFixedThreadPool(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)),
					runnable -> {
						Thread thread = new Thread(runnable, "Little Chemistry level preview");
						thread.setDaemon(true);
						return thread;
					});
			try {
				List<Future<?>> jobs = new ArrayList<>();
				for (int index = 0; index < canvases.length; index++) {
					int at = index;
					jobs.add(pool.submit(() -> {
						try {
							canvases[at] = binding.run(chunkX0 + at % chunks, chunkZ0 + at / chunks, LevelBinding.CHUNK_NANOS);
						} catch (RuntimeException | LevelBudget.Exceeded | StackOverflowError failure) {
							failures[at] = failure.toString();
						}
					}));
				}
				for (Future<?> job : jobs) {
					try {
						job.get();
					} catch (Exception interrupted) {
						// Recorded as a missing canvas.
					}
				}
			} finally {
				pool.shutdownNow();
			}
			this.floorY = floor();
		}

		LevelCanvas canvas(int x, int z) {
			int cx = (x >> 4) - chunkX0, cz = (z >> 4) - chunkZ0;
			if (cx < 0 || cz < 0 || cx >= chunks || cz >= chunks) return null;
			return canvases[cz * chunks + cx];
		}

		int id(int x, int y, int z) {
			LevelCanvas canvas = canvas(x, z);
			int ly = y - binding.minY;
			if (canvas == null || ly < 0 || ly >= binding.height) return -1;
			return canvas.idAt(x & 15, ly, z & 15);
		}

		boolean solid(int id) {
			return id > LevelPalette.AIR && !binding.palette.byId(id).state.isAir()
					&& !binding.palette.byId(id).state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,
					net.minecraft.core.BlockPos.ZERO).isEmpty();
		}

		/**
		 * The walking floor: where most arrival points stand, else the lowest y that is nearly as common a floor (solid
		 * with two free blocks above) as the most common one, so a roof over the level does not count.
		 */
		private int floor() {
			int[] arrivals = new int[binding.height];
			int arrivalCount = 0;
			for (LevelMarker marker : markers()) {
				int ly = marker.y() - 1 - binding.minY;
				if (marker.kind().equals(LevelMarker.ARRIVAL) && ly >= 0 && ly < binding.height) {
					arrivals[ly]++;
					arrivalCount++;
				}
			}
			if (arrivalCount > 0) {
				int best = 0;
				for (int ly = 1; ly < arrivals.length; ly++) if (arrivals[ly] > arrivals[best]) best = ly;
				return binding.minY + best;
			}
			int[] counts = new int[binding.height];
			for (LevelCanvas canvas : canvases) {
				if (canvas == null) continue;
				for (int lz = 0; lz < 16; lz += 2) {
					for (int lx = 0; lx < 16; lx += 2) {
						for (int ly = 0; ly + 2 < binding.height; ly++) {
							if (solid(canvas.idAt(lx, ly, lz)) && !solid(canvas.idAt(lx, ly + 1, lz)) && !solid(canvas.idAt(lx, ly + 2, lz))) {
								counts[ly]++;
							}
						}
					}
				}
			}
			int most = 0;
			for (int count : counts) most = Math.max(most, count);
			for (int ly = 0; ly < counts.length; ly++) if (counts[ly] > 0 && counts[ly] * 2 >= most) return binding.minY + ly;
			return binding.minY;
		}

		List<LevelMarker> markers() {
			List<LevelMarker> all = new ArrayList<>();
			for (LevelCanvas canvas : canvases) if (canvas != null) all.addAll(canvas.markers);
			return all;
		}

		List<LevelCanvas.Container> containers() {
			List<LevelCanvas.Container> all = new ArrayList<>();
			for (LevelCanvas canvas : canvases) if (canvas != null) all.addAll(canvas.containers);
			return all;
		}

		int failedChunks() {
			int count = 0;
			for (String failure : failures) if (failure != null) count++;
			return count;
		}

		String firstFailure() {
			for (int index = 0; index < failures.length; index++) {
				if (failures[index] != null) {
					return "chunk (" + (chunkX0 + index % chunks) + ", " + (chunkZ0 + index / chunks) + "): " + failures[index];
				}
			}
			return null;
		}
	}

	/** Plan view cut at {@code cutY} (walls and floors), lights tinted, markers drawn; {@code scale} pixels per block. */
	static PreviewImage plan(Area area, int x0, int z0, int size, int cutY, int scale) {
		PreviewImage image = new PreviewImage(size * scale, size * scale, 0xFF000000);
		LevelBinding binding = area.binding;
		for (int dz = 0; dz < size; dz++) {
			for (int dx = 0; dx < size; dx++) {
				int x = x0 + dx, z = z0 + dz;
				LevelCanvas canvas = area.canvas(x, z);
				int color;
				if (canvas == null) {
					color = (dx + dz & 4) == 0 ? FAILED : 0xFF000000;
				} else {
					color = 0xFF000000;
					for (int y = cutY; y >= binding.minY; y--) {
						int id = area.id(x, y, z);
						if (id <= LevelPalette.AIR || binding.palette.byId(id).isAir()) continue;
						color = binding.palette.byId(id).color;
						if (y == cutY) color = shade(color, 0.62);
						else if (y < cutY - 1) color = shade(color, Math.max(0.35, 1 - (cutY - 1 - y) * 0.08));
						break;
					}
					int light = 0;
					for (int y = cutY; y <= Math.min(cutY + 16, binding.minY + binding.height - 1); y++) {
						int id = area.id(x, y, z);
						if (id > LevelPalette.AIR) light = Math.max(light, binding.palette.light(id));
					}
					if (light > 0) color = blend(color, 0xFFFFF0A0, 0.25 + light * 0.03);
				}
				image.fill(dx * scale, dz * scale, scale, scale, color);
			}
		}
		marks(image, area, x0, z0, size, scale);
		return image;
	}

	/** The uppermost block of every column, shaded by height. */
	static PreviewImage surface(Area area, int x0, int z0, int size, int scale) {
		PreviewImage image = new PreviewImage(size * scale, size * scale, 0xFF000000);
		LevelBinding binding = area.binding;
		for (int dz = 0; dz < size; dz++) {
			for (int dx = 0; dx < size; dx++) {
				int x = x0 + dx, z = z0 + dz;
				int color = area.canvas(x, z) == null ? FAILED : 0xFF000000;
				for (int y = binding.minY + binding.height - 1; y >= binding.minY; y--) {
					int id = area.id(x, y, z);
					if (id <= LevelPalette.AIR || binding.palette.byId(id).isAir()) continue;
					double t = (y - binding.minY) / (double) Math.max(1, binding.height - 1);
					color = shade(binding.palette.byId(id).color, 0.55 + 0.45 * t);
					break;
				}
				image.fill(dx * scale, dz * scale, scale, scale, color);
			}
		}
		return image;
	}

	/** A vertical slice along x (at z) or along z (at x), y up. */
	static PreviewImage slice(Area area, boolean alongX, int fixed, int from, int length, int scale) {
		LevelBinding binding = area.binding;
		PreviewImage image = new PreviewImage(length * scale, binding.height * scale, 0xFF101018);
		for (int along = 0; along < length; along++) {
			for (int ly = 0; ly < binding.height; ly++) {
				int x = alongX ? from + along : fixed;
				int z = alongX ? fixed : from + along;
				int id = area.id(x, binding.minY + ly, z);
				int color = id < 0 ? FAILED : id <= LevelPalette.AIR || binding.palette.byId(id).isAir() ? 0xFF101018
						: binding.palette.byId(id).color;
				if (id > LevelPalette.AIR && binding.palette.light(id) > 0) color = blend(color, 0xFFFFF0A0, 0.5);
				image.fill(along * scale, (binding.height - 1 - ly) * scale, scale, scale, color);
			}
		}
		return image;
	}

	private static void marks(PreviewImage image, Area area, int x0, int z0, int size, int scale) {
		int dot = Math.max(1, scale);
		int big = Math.max(3, scale);
		for (LevelCanvas.Container container : area.containers()) {
			dot(image, container.x() - x0, container.z() - z0, size, scale, dot, CONTAINER);
		}
		for (LevelMarker marker : area.markers()) {
			int color = marker.kind().equals(LevelMarker.ARRIVAL) ? ARRIVAL : marker.kind().equals(LevelMarker.SPAWN) ? SPAWN : MARKER;
			dot(image, marker.x() - x0, marker.z() - z0, size, scale, marker.kind().equals(LevelMarker.ARRIVAL) ? big : dot, color);
		}
	}

	private static void dot(PreviewImage image, int dx, int dz, int size, int scale, int width, int color) {
		if (dx < 0 || dz < 0 || dx >= size || dz >= size) return;
		int cx = dx * scale + scale / 2, cz = dz * scale + scale / 2;
		image.fill(cx - width / 2, cz - width / 2, width, width, color);
	}

	static int shade(int argb, double factor) {
		int r = (int) Math.min(255, ((argb >> 16) & 0xFF) * factor);
		int g = (int) Math.min(255, ((argb >> 8) & 0xFF) * factor);
		int b = (int) Math.min(255, (argb & 0xFF) * factor);
		return 0xFF000000 | r << 16 | g << 8 | b;
	}

	static int blend(int a, int b, double t) {
		t = Math.max(0, Math.min(1, t));
		int r = (int) (((a >> 16) & 0xFF) * (1 - t) + ((b >> 16) & 0xFF) * t);
		int g = (int) (((a >> 8) & 0xFF) * (1 - t) + ((b >> 8) & 0xFF) * t);
		int bl = (int) ((a & 0xFF) * (1 - t) + (b & 0xFF) * t);
		return 0xFF000000 | r << 16 | g << 8 | bl;
	}

	/** A titled panel: {@code title} above {@code body}. */
	static PreviewImage titled(String title, PreviewImage body) {
		int top = PreviewImage.labelHeight() + 6;
		PreviewImage panel = new PreviewImage(Math.max(body.width(), PreviewImage.textWidth(title) + 8), body.height() + top, 0xFF303030);
		panel.label(title, 4, 3);
		panel.blit(body, 0, top);
		return panel;
	}

	/** Everything at once for a sheet: the files written and a text report. */
	record Rendered(List<String[]> sheets, String report) {
	}

	/**
	 * Renders a level's sheets into {@code directory} (file prefix {@code prefix}) around (centerX, centerZ) with
	 * {@code radius} blocks (plan and surface at 1 px per block, slices and the close-up enlarged).
	 */
	static Rendered render(LevelBinding binding, int centerX, int centerZ, int radius, java.nio.file.Path directory, String prefix)
			throws java.io.IOException {
		long started = System.nanoTime();
		Area area = new Area(binding, centerX, centerZ, radius);
		long elapsed = System.nanoTime() - started;
		int size = radius * 2;
		int x0 = centerX - radius, z0 = centerZ - radius;
		int cut = Math.min(area.floorY + 1, binding.minY + binding.height - 1);
		int scale = size <= 256 ? 2 : 1;
		List<PreviewImage> panels = new ArrayList<>();
		panels.add(titled("PLAN AT Y " + cut + " (" + size + "X" + size + ")", plan(area, x0, z0, size, cut, scale)));
		panels.add(titled("FROM ABOVE", surface(area, x0, z0, size, scale)));
		PreviewImage map = PreviewImage.grid(panels, 2);
		List<String[]> sheets = new ArrayList<>();
		java.nio.file.Files.createDirectories(directory);
		map.writePng(directory.resolve(prefix + "-map.png"));
		sheets.add(new String[] {prefix + "-map.png", "left: a " + size + "x" + size + "-block plan around x " + centerX + " z "
				+ centerZ + " cut at y " + cut + " (one above the most common walking floor, y " + area.floorY + "): blocks at the "
				+ "cut are walls (darkened), below it the floor (darker the deeper), yellow tint where a light-emitting block hangs "
				+ "within 16 above; green squares arrival points, red spawns, gold containers, cyan other markers, magenta-black "
				+ "checks chunks that failed. Right: the uppermost block of each column, brighter = higher. Colours are map "
				+ "colours (generated blocks: their texture's average)"});
		int sliceLength = Math.min(size, 256);
		int sliceScale = Math.max(1, Math.min(4, 512 / Math.max(sliceLength, binding.height)));
		List<PreviewImage> slices = new ArrayList<>();
		slices.add(titled("SLICE ALONG X AT Z " + centerZ, slice(area, true, centerZ, centerX - sliceLength / 2, sliceLength, sliceScale)));
		slices.add(titled("SLICE ALONG Z AT X " + centerX, slice(area, false, centerX, centerZ - sliceLength / 2, sliceLength, sliceScale)));
		PreviewImage.grid(slices, 1).writePng(directory.resolve(prefix + "-slice.png"));
		sheets.add(new String[] {prefix + "-slice.png", "vertical slices " + sliceLength + " blocks long through the centre, y "
				+ binding.minY + " at the bottom to " + (binding.minY + binding.height - 1) + " at the top, " + sliceScale
				+ " px per block; light-emitting blocks tinted yellow"});
		LevelMarker arrival = null;
		long best = Long.MAX_VALUE;
		for (LevelMarker marker : area.markers()) {
			if (!marker.kind().equals(LevelMarker.ARRIVAL)) continue;
			long distance = (long) (marker.x() - centerX) * (marker.x() - centerX) + (long) (marker.z() - centerZ) * (marker.z() - centerZ);
			if (distance < best) {
				best = distance;
				arrival = marker;
			}
		}
		int detailX = arrival == null ? centerX : arrival.x(), detailZ = arrival == null ? centerZ : arrival.z();
		int detailY = arrival == null ? cut : arrival.y();
		int detail = Math.min(48, size);
		PreviewImage close = plan(area, detailX - detail / 2, detailZ - detail / 2, detail, Math.min(detailY + 1,
				binding.minY + binding.height - 1), 8);
		titled("CLOSE-UP AT " + detailX + " " + detailY + " " + detailZ, close).writePng(directory.resolve(prefix + "-detail.png"));
		sheets.add(new String[] {prefix + "-detail.png", detail + "x" + detail + " blocks at 8 px per block around " + (arrival == null
				? "the centre (no arrival point found)" : "the nearest arrival point (" + detailX + ", " + detailY + ", " + detailZ + ")")
				+ ", cut one above the arrival's feet, same colours as the map"});
		StringBuilder report = new StringBuilder();
		int markers = 0, arrivals = 0, spawns = 0;
		for (LevelMarker marker : area.markers()) {
			markers++;
			if (marker.kind().equals(LevelMarker.ARRIVAL)) arrivals++;
			if (marker.kind().equals(LevelMarker.SPAWN)) spawns++;
		}
		long empty = 0;
		for (LevelCanvas canvas : area.canvases) if (canvas != null && canvas.written == 0) empty++;
		report.append(String.format(Locale.ROOT, "%d chunks in %.0f ms (%s); %d failed%s; %d empty; walking floor y %d; %d arrival "
				+ "points, %d spawns, %d other markers, %d containers; %d block states used",
				area.canvases.length, elapsed / 1e6, binding.stats.describe(), area.failedChunks(),
				area.firstFailure() == null ? "" : " (first: " + area.firstFailure() + ")", empty, area.floorY, arrivals, spawns,
				markers - arrivals - spawns, area.containers().size(), binding.palette.size() - 2));
		return new Rendered(sheets, report.toString());
	}
}
