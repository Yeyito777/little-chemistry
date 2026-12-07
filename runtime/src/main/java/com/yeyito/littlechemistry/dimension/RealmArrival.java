package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.worldgen.WorldgenBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Safe arrival in a realm: a dry, solid spot with two blocks of air near the wanted column (open realms: the surface;
 * enclosed ones: a cave floor above the fluid sea), else a platform of the realm's platform block built there (over
 * void, an ocean, or inside solid rock, with room carved above it). Runs on the server thread and generates the few
 * chunks it looks at.
 */
public final class RealmArrival {
	private static final int SEARCH_RADIUS = 24;
	private static final int STEP = 6;

	private static final java.util.List<java.util.function.Function<ServerLevel, @Nullable RealmArrivalPoints>> POINTS =
			new java.util.concurrent.CopyOnWriteArrayList<>();

	private RealmArrival() {
	}

	/**
	 * Registers a source of generator-provided arrival points: for a level, return its points, or null when the
	 * provider does not handle that level. Providers are asked in registration order.
	 */
	public static void registerPoints(java.util.function.Function<ServerLevel, @Nullable RealmArrivalPoints> provider) {
		POINTS.add(java.util.Objects.requireNonNull(provider));
	}

	/** The arrival points a registered provider offers for {@code level}, or null. */
	public static @Nullable RealmArrivalPoints pointsFor(ServerLevel level) {
		for (var provider : POINTS) {
			RealmArrivalPoints points = provider.apply(level);
			if (points != null) return points;
		}
		return null;
	}

	/** Feet position for an arrival near column {@code near} (its y is ignored). */
	public static Vec3 find(ServerLevel level, DynamicContentDefinition definition, BlockPos near) {
		return find(level, definition, near, SEARCH_RADIUS);
	}

	/**
	 * Feet position of safe ground near column {@code near} within {@code radius} in any level ({@code definition} is
	 * the level's realm, or null): the level generator's arrival point near it when one is registered
	 * ({@link #registerPoints}), else searched ground, else a platform.
	 */
	public static Vec3 find(ServerLevel level, @Nullable DynamicContentDefinition definition, BlockPos near, int radius) {
		// A generator that knows its level's arrival points (a maze's open cells) answers first.
		try {
			RealmArrivalPoints points = pointsFor(level);
			BlockPos point = points == null ? null : points.arrivalNear(level, near, null);
			if (point != null) return Vec3.atBottomCenterOf(point);
		} catch (RuntimeException failure) {
			RealmFiles.LOGGER.warn("Arrival points of {} failed; searching for ground", level.dimension().identifier(), failure);
		}
		long started = System.nanoTime();
		boolean open = definition != null ? definition.dimension().sky().skylight() : !level.dimensionType().hasCeiling();
		int seaLevel = definition != null ? definition.dimension().terrain().effectiveSeaLevel() : level.getSeaLevel();
		BlockPos found = null;
		int step = Math.max(1, Math.min(STEP, radius));
		for (int ring = 0; ring <= Math.max(0, radius) && found == null; ring += step) {
			for (int dx = -ring; dx <= ring && found == null; dx += step) {
				for (int dz = -ring; dz <= ring && found == null; dz += step) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
					found = standable(level, open, seaLevel, near.getX() + dx, near.getZ() + dz);
				}
			}
		}
		if (found == null) {
			found = platform(level, definition, open, seaLevel, near.getX(), near.getZ());
			DynamicDimensions.STATS.platforms++;
		}
		DynamicDimensions.STATS.arrivals++;
		DynamicDimensions.STATS.arrivalNanos += System.nanoTime() - started;
		return Vec3.atBottomCenterOf(found);
	}

	/** A spot whose floor is sturdy and dry with two free blocks above, in column (x, z), or null. */
	static @Nullable BlockPos standable(ServerLevel level, DynamicDimensionSpec spec, int x, int z) {
		return standable(level, spec.sky().skylight(), spec.terrain().effectiveSeaLevel(), x, z);
	}

	static @Nullable BlockPos standable(ServerLevel level, boolean open, int seaLevel, int x, int z) {
		level.getChunk(x >> 4, z >> 4);
		if (open) {
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			BlockPos feet = new BlockPos(x, top, z);
			return top > level.getMinY() + 2 && top < level.getMaxY() - 3 && fits(level, feet) ? feet : null;
		}
		int bottom = Math.max(level.getMinY() + 2, seaLevel + 1);
		for (int y = bottom; y < Math.min(level.getMaxY() - 3, Math.max(bottom + 1, level.getMinY() + level.getHeight() - 3)); y++) {
			BlockPos feet = new BlockPos(x, y, z);
			if (fits(level, feet)) return feet;
		}
		return null;
	}

	static boolean fits(ServerLevel level, BlockPos feet) {
		BlockPos below = feet.below();
		BlockState floor = level.getBlockState(below);
		if (!floor.getFluidState().isEmpty() || !floor.isFaceSturdy(level, below, Direction.UP)) return false;
		if (floor.is(Blocks.BEDROCK) && feet.getY() > 100) return false;
		for (int up = 0; up < 2; up++) {
			BlockState space = level.getBlockState(feet.above(up));
			if (!space.getFluidState().isEmpty() || !space.getCollisionShape(level, feet.above(up)).isEmpty()) return false;
			if (space.is(Blocks.FIRE) || space.is(Blocks.LAVA)) return false;
		}
		return true;
	}

	/** Builds a 5x5 platform with a 5x5x4 room of air above it and returns the feet position at its centre. */
	static BlockPos platform(ServerLevel level, @Nullable DynamicContentDefinition definition, boolean open, int seaLevel,
			int x, int z) {
		level.getChunk(x >> 4, z >> 4);
		int y;
		if (open) {
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			y = top <= level.getMinY() + 2 ? Math.max(Math.min(64, level.getMaxY() - 8), seaLevel + 1) : Math.max(top, seaLevel + 1);
		} else {
			y = Math.max(seaLevel + 8, level.getMinY() + 10);
		}
		y = Math.max(level.getMinY() + 1, Math.min(y, level.getMaxY() - 6));
		WorldgenBlocks.Source floor = new WorldgenBlocks.Vanilla(Blocks.STONE.defaultBlockState());
		if (definition != null) {
			try {
				floor = RealmBuilder.placeable(definition.dimension().platform(), definition, DynamicDimensions.catalogByName(),
						"arrival platform");
			} catch (RuntimeException unresolved) {
				RealmFiles.LOGGER.warn("Realm {}: platform block {} unavailable ({}); using stone", definition.name(),
						definition.dimension().platform(), unresolved.getMessage());
			}
		}
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				BlockPos base = new BlockPos(x + dx, y - 1, z + dz);
				floor.place(level, base, level.getBlockState(base), -1, Rotation.NONE);
				for (int up = 0; up < 4; up++) {
					level.setBlock(base.above(1 + up), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				}
			}
		}
		return new BlockPos(x, y, z);
	}
}
