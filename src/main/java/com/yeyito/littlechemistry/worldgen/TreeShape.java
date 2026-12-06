package com.yeyito.littlechemistry.worldgen;

import net.minecraft.util.RandomSource;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plans a {@link DynamicTreeSpec}: trunk and canopy positions relative to the sapling (x/z centred on it, y = 0 at the
 * sapling), with each leaf's distance to the trunk the way vanilla leaves count it. Pure, so previews and tests share
 * the shape the world gets. Leaves 7 or more steps from the trunk are left out, as they would decay at once.
 */
public final class TreeShape {
	/** One planned block: a trunk log, or a leaf {@code distance} (1-7) steps from the nearest log. */
	public record Part(int x, int y, int z, boolean log, int distance) {
	}

	private TreeShape() {
	}

	public static List<Part> plan(DynamicTreeSpec tree, RandomSource random) {
		int height = tree.minHeight() + random.nextInt(tree.maxHeight() - tree.minHeight() + 1);
		int r = tree.radius();
		Map<Long, Boolean> blocks = new LinkedHashMap<>();
		for (int y = 0; y < height; y++) blocks.put(key(0, y, 0), true);
		switch (tree.canopy()) {
			case BLOB -> {
				for (int y = height - 3; y <= height; y++) {
					boolean upper = y >= height - 1;
					int radius = upper ? Math.max(1, r - 1) : r;
					for (int x = -radius; x <= radius; x++) {
						for (int z = -radius; z <= radius; z++) {
							boolean corner = Math.abs(x) == radius && Math.abs(z) == radius;
							if (corner && (upper || random.nextBoolean())) continue;
							leaf(blocks, x, y, z);
						}
					}
				}
			}
			case ROUND -> {
				int centre = height - 1;
				double reach = (r + 0.5) * (r + 0.5);
				for (int y = centre - r; y <= centre + r; y++) {
					for (int x = -r; x <= r; x++) {
						for (int z = -r; z <= r; z++) {
							int dy = y - centre;
							if (x * x + dy * dy + z * z <= reach) leaf(blocks, x, y, z);
						}
					}
				}
			}
			case CONE -> {
				int layers = Math.min(height - 1, 2 * r + 2);
				for (int layer = 0; layer < layers; layer++) {
					int y = height - layer;
					int radius = Math.min(r, (layer + 1) / 2);
					circle(blocks, y, radius);
				}
			}
			case FLAT -> {
				circle(blocks, height, r);
				circle(blocks, height + 1, Math.max(0, r - 2));
			}
		}
		return distances(blocks);
	}

	/** Lowest and highest planned y and the widest reach, for room checks and previews. */
	public static int[] bounds(List<Part> parts) {
		int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE, reach = 0;
		for (Part part : parts) {
			minY = Math.min(minY, part.y());
			maxY = Math.max(maxY, part.y());
			reach = Math.max(reach, Math.max(Math.abs(part.x()), Math.abs(part.z())));
		}
		return new int[] {minY, maxY, reach};
	}

	private static void circle(Map<Long, Boolean> blocks, int y, int radius) {
		for (int x = -radius; x <= radius; x++) {
			for (int z = -radius; z <= radius; z++) {
				if (x * x + z * z <= radius * radius + radius) leaf(blocks, x, y, z);
			}
		}
	}

	private static void leaf(Map<Long, Boolean> blocks, int x, int y, int z) {
		if (y < 1) return;
		blocks.putIfAbsent(key(x, y, z), false);
	}

	/** Breadth-first from every log through leaves, like {@code LeavesBlock}'s distance (capped at 7). */
	private static List<Part> distances(Map<Long, Boolean> blocks) {
		Map<Long, Integer> distance = new HashMap<>();
		ArrayDeque<Long> queue = new ArrayDeque<>();
		for (Map.Entry<Long, Boolean> entry : blocks.entrySet()) {
			if (entry.getValue()) {
				distance.put(entry.getKey(), 0);
				queue.add(entry.getKey());
			}
		}
		int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
		while (!queue.isEmpty()) {
			long at = queue.poll();
			int d = distance.get(at);
			if (d >= 7) continue;
			for (int[] step : steps) {
				long next = key(x(at) + step[0], y(at) + step[1], z(at) + step[2]);
				if (Boolean.FALSE.equals(blocks.get(next)) && !distance.containsKey(next)) {
					distance.put(next, d + 1);
					queue.add(next);
				}
			}
		}
		List<Part> parts = new ArrayList<>(blocks.size());
		for (Map.Entry<Long, Boolean> entry : blocks.entrySet()) {
			long at = entry.getKey();
			int away = entry.getValue() ? 0 : distance.getOrDefault(at, 7);
			if (away >= 7) continue; // Too far from the trunk: vanilla leaves there would decay at once.
			parts.add(new Part(x(at), y(at), z(at), entry.getValue(), away));
		}
		return parts;
	}

	private static long key(int x, int y, int z) {
		return ((long) (x + 512) & 0x3FF) << 20 | ((long) (y + 512) & 0x3FF) << 10 | (long) (z + 512) & 0x3FF;
	}

	private static int x(long key) {
		return (int) (key >> 20 & 0x3FF) - 512;
	}

	private static int y(long key) {
		return (int) (key >> 10 & 0x3FF) - 512;
	}

	private static int z(long key) {
		return (int) (key & 0x3FF) - 512;
	}
}
