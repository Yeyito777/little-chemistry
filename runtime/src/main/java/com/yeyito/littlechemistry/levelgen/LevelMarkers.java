package com.yeyito.littlechemistry.levelgen;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Behavior-side lookup of a generated level's markers (props, rooms, exits, arrivals the generator named), recomputed
 * from the generator, so it works for chunks that were never loaded and needs no saved data.
 */
public final class LevelMarkers {
	private LevelMarkers() {
	}

	/** Whether {@code level} is a realm with a generated level. */
	public static boolean isGenerated(Level level) {
		return level instanceof ServerLevel server && server.getChunkSource().getGenerator() instanceof LevelChunkGenerator;
	}

	/** Markers of {@code kind} (null: all) within {@code radius} blocks (horizontal, at most 256) of {@code center}, nearest first. */
	public static List<LevelMarker> near(ServerLevel level, BlockPos center, @Nullable String kind, int radius) {
		if (!(level.getChunkSource().getGenerator() instanceof LevelChunkGenerator generator)) return List.of();
		LevelBinding binding = generator.handle.current();
		if (binding == null) return List.of();
		radius = Math.max(0, Math.min(radius, 256));
		List<LevelMarker> result = new ArrayList<>();
		long limit = (long) radius * radius;
		for (int cx = (center.getX() - radius) >> 4; cx <= (center.getX() + radius) >> 4; cx++) {
			for (int cz = (center.getZ() - radius) >> 4; cz <= (center.getZ() + radius) >> 4; cz++) {
				for (LevelMarker marker : binding.markers(cx, cz)) {
					if (kind != null && !marker.kind().equals(kind)) continue;
					long dx = marker.x() - center.getX(), dz = marker.z() - center.getZ();
					if (dx * dx + dz * dz <= limit) result.add(marker);
				}
			}
		}
		result.sort(Comparator.comparingLong(marker -> (long) (marker.x() - center.getX()) * (marker.x() - center.getX())
				+ (long) (marker.z() - center.getZ()) * (marker.z() - center.getZ())));
		return result;
	}

	/** Feet position of the nearest arrival marker with {@code tag} (null: default) near {@code center}, or null. */
	public static @Nullable BlockPos arrival(ServerLevel level, BlockPos center, @Nullable String tag) {
		if (!(level.getChunkSource().getGenerator() instanceof LevelChunkGenerator generator)) return null;
		return LevelArrivals.nearest(generator.handle, center.getX(), center.getZ(), tag);
	}
}
