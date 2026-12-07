package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.LittleChemistry;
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
		long started = System.nanoTime();
		DynamicDimensionSpec spec = definition.dimension();
		BlockPos found = null;
		for (int ring = 0; ring <= SEARCH_RADIUS && found == null; ring += STEP) {
			for (int dx = -ring; dx <= ring && found == null; dx += STEP) {
				for (int dz = -ring; dz <= ring && found == null; dz += STEP) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
					found = standable(level, spec, near.getX() + dx, near.getZ() + dz);
				}
			}
		}
		if (found == null) {
			found = platform(level, definition, near.getX(), near.getZ());
			DynamicDimensions.STATS.platforms++;
		}
		DynamicDimensions.STATS.arrivals++;
		DynamicDimensions.STATS.arrivalNanos += System.nanoTime() - started;
		return Vec3.atBottomCenterOf(found);
	}

	/** A spot whose floor is sturdy and dry with two free blocks above, in column (x, z), or null. */
	static @Nullable BlockPos standable(ServerLevel level, DynamicDimensionSpec spec, int x, int z) {
		level.getChunk(x >> 4, z >> 4);
		int seaLevel = spec.terrain().effectiveSeaLevel();
		if (spec.sky().skylight()) {
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			BlockPos feet = new BlockPos(x, top, z);
			return top > level.getMinY() + 2 && top < level.getMaxY() - 3 && fits(level, feet) ? feet : null;
		}
		int bottom = Math.max(level.getMinY() + 2, seaLevel + 1);
		for (int y = bottom; y < Math.min(level.getMaxY() - 3, 120); y++) {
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
	static BlockPos platform(ServerLevel level, DynamicContentDefinition definition, int x, int z) {
		DynamicDimensionSpec spec = definition.dimension();
		level.getChunk(x >> 4, z >> 4);
		int seaLevel = spec.terrain().effectiveSeaLevel();
		int y;
		if (spec.sky().skylight()) {
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			y = top <= level.getMinY() + 2 ? Math.max(64, seaLevel + 1) : Math.max(top, seaLevel + 1);
		} else {
			y = Math.max(seaLevel + 8, level.getMinY() + 10);
		}
		y = Math.min(y, level.getMaxY() - 6);
		WorldgenBlocks.Source floor;
		try {
			floor = RealmBuilder.placeable(spec.platform(), definition, DynamicDimensions.catalogByName(), "arrival platform");
		} catch (RuntimeException unresolved) {
			LittleChemistry.LOGGER.warn("Realm {}: platform block {} unavailable ({}); using stone", definition.name(),
					spec.platform(), unresolved.getMessage());
			floor = new WorldgenBlocks.Vanilla(Blocks.STONE.defaultBlockState());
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
