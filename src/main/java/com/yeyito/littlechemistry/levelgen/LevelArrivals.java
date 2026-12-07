package com.yeyito.littlechemistry.levelgen;

import com.yeyito.littlechemistry.dimension.RealmArrivalPoints;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/** Generated levels' arrival points for the realm arrival rules: the nearest arrival marker, found without the world. */
final class LevelArrivals {
	static final int RADIUS_CHUNKS = 8;

	private LevelArrivals() {
	}

	static @Nullable RealmArrivalPoints pointsFor(ServerLevel level) {
		if (!(level.getChunkSource().getGenerator() instanceof LevelChunkGenerator generator)) return null;
		return (target, near, tag) -> nearest(generator.handle, near.getX(), near.getZ(), tag);
	}

	/**
	 * Feet position of the arrival marker nearest (x, z) within {@link #RADIUS_CHUNKS} chunks whose tag is {@code tag}
	 * (null: an untagged one, else any), or null.
	 */
	static @Nullable BlockPos nearest(LevelGenerators.Handle handle, int x, int z, @Nullable String tag) {
		LevelBinding binding = handle.current();
		if (binding == null) return null;
		return nearest(binding, x, z, tag);
	}

	static @Nullable BlockPos nearest(LevelBinding binding, int x, int z, @Nullable String tag) {
		int centerX = x >> 4, centerZ = z >> 4;
		BlockPos best = null, bestAny = null;
		long bestDistance = Long.MAX_VALUE, bestAnyDistance = Long.MAX_VALUE;
		for (int ring = 0; ring <= RADIUS_CHUNKS; ring++) {
			long ringNear = (long) Math.max(0, ring - 1) * 16;
			if (best != null && ringNear * ringNear > bestDistance) break;
			for (int dx = -ring; dx <= ring; dx++) {
				for (int dz = -ring; dz <= ring; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
					for (LevelMarker marker : binding.markers(centerX + dx, centerZ + dz)) {
						if (!marker.kind().equals(LevelMarker.ARRIVAL)) continue;
						long distance = (long) (marker.x() - x) * (marker.x() - x) + (long) (marker.z() - z) * (marker.z() - z);
						boolean exact = tag == null ? marker.value().isEmpty() : marker.value().equals(tag);
						if (exact && distance < bestDistance) {
							bestDistance = distance;
							best = new BlockPos(marker.x(), marker.y(), marker.z());
						}
						if (tag == null && distance < bestAnyDistance) {
							bestAnyDistance = distance;
							bestAny = new BlockPos(marker.x(), marker.y(), marker.z());
						}
					}
				}
			}
		}
		return best != null ? best : bestAny;
	}
}
