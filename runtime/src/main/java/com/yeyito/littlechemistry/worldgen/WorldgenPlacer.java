package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.worldgen.WorldgenBlocks.Source;
import com.yeyito.littlechemistry.worldgen.WorldgenIndex.Ore;
import com.yeyito.littlechemistry.worldgen.WorldgenIndex.Patch;
import com.yeyito.littlechemistry.worldgen.WorldgenIndex.Structure;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The placement algorithms. Every rule gets its own random seeded from the world seed, the chunk, and the rule, so a
 * chunk's natural content does not depend on which other inventions exist. Writes stay within 7 blocks of the chunk
 * (the decoration step may write into the eight neighbours).
 */
public final class WorldgenPlacer {
	private static final int REACH = 7;

	private WorldgenPlacer() {
	}

	static RandomSource random(long worldSeed, ChunkPos chunk, String name, int kind, int index) {
		long seed = worldSeed ^ chunk.x() * 341_873_128_712L ^ chunk.z() * 132_897_987_541L
				^ (long) name.hashCode() * 0x9E3779B97F4A7C15L ^ kind * 0x632BE59BD9B4E019L ^ index * 0xBF58476D1CE4E5B9L;
		return RandomSource.create(seed);
	}

	/** How many of {@code average} happen in one chunk: the whole part plus a chance for the fraction. */
	public static int count(float average, RandomSource random) {
		int whole = (int) average;
		return whole + (random.nextFloat() < average - whole ? 1 : 0);
	}

	// ---- ores

	public static int ores(WorldGenLevel level, ChunkPos chunk, String dimension, List<Ore> ores) {
		int placed = 0;
		for (Ore ore : ores) {
			if (!ore.where().dimension(dimension)) continue;
			DynamicOreVein vein = ore.vein();
			RandomSource random = random(level.getSeed(), chunk, ore.definition().name(), 1, ore.index());
			int veins = count(vein.veinsPerChunk(), random);
			int done = 0;
			for (int index = 0; index < veins; index++) {
				int y = veinY(vein, random);
				BlockPos center = new BlockPos(chunk.getMinBlockX() + random.nextInt(16), y, chunk.getMinBlockZ() + random.nextInt(16));
				if (level.isOutsideBuildHeight(center) || !ore.where().biome(level.getBiome(center))) continue;
				done += vein(level, center, vein, ore, random);
			}
			placed += done;
			NaturalWorldgen.STATS.count("ore", ore.definition().name(), done);
		}
		return placed;
	}

	/** A random-walk blob of up to {@code size} blocks around {@code center}. */
	static int vein(WorldGenLevel level, BlockPos center, DynamicOreVein vein, Ore ore, RandomSource random) {
		return vein(center, vein.size(), random, position -> tryOre(level, position, vein, ore, random));
	}

	/**
	 * The vein walk itself, shared with previews: grows from {@code center} by random face steps (within 7 blocks) until
	 * {@code size} blocks were placed or 6 x size steps were tried; {@code place} says whether a position took the ore.
	 */
	public static int vein(BlockPos center, int size, RandomSource random, java.util.function.Predicate<BlockPos> place) {
		List<BlockPos> grown = new ArrayList<>();
		Set<Long> seen = new HashSet<>();
		grown.add(center);
		seen.add(center.asLong());
		int placed = 0;
		if (place.test(center)) placed++;
		for (int attempt = 0; attempt < size * 6 && placed < size; attempt++) {
			BlockPos from = grown.get(random.nextInt(grown.size()));
			BlockPos next = from.relative(Direction.getRandom(random));
			if (Math.abs(next.getX() - center.getX()) > REACH || Math.abs(next.getZ() - center.getZ()) > REACH
					|| Math.abs(next.getY() - center.getY()) > REACH || !seen.add(next.asLong())) continue;
			if (place.test(next)) {
				placed++;
				grown.add(next);
			}
		}
		return placed;
	}

	/** A vein centre height: uniform in minY..maxY, or the mean of two uniform draws (triangle). */
	public static int veinY(DynamicOreVein vein, RandomSource random) {
		int span = vein.maxY() - vein.minY() + 1;
		return vein.triangle() ? (vein.minY() + random.nextInt(span) + vein.minY() + random.nextInt(span)) / 2
				: vein.minY() + random.nextInt(span);
	}

	private static boolean tryOre(WorldGenLevel level, BlockPos position, DynamicOreVein vein, Ore ore, RandomSource random) {
		if (level.isOutsideBuildHeight(position)) return false;
		BlockState current = level.getBlockState(position);
		if (!ore.replaces().test(current)) return false;
		if (vein.airExposure() > 0 && random.nextFloat() < vein.airExposure() && touchesAir(level, position)) return false;
		return ore.block().place(level, position, current, -1, Rotation.NONE);
	}

	private static boolean touchesAir(WorldGenLevel level, BlockPos position) {
		for (Direction direction : Direction.values()) if (level.getBlockState(position.relative(direction)).isAir()) return true;
		return false;
	}

	// ---- patches

	public static int patches(WorldGenLevel level, ChunkPos chunk, String dimension, List<Patch> patches) {
		int placed = 0;
		for (Patch patch : patches) {
			if (!patch.where().dimension(dimension)) continue;
			DynamicPlantPatch rule = patch.patch();
			RandomSource random = random(level.getSeed(), chunk, patch.definition().name(), 2, patch.index());
			int count = count(rule.patchesPerChunk(), random);
			int done = 0;
			for (int index = 0; index < count; index++) {
				int x = chunk.getMinBlockX() + random.nextInt(16);
				int z = chunk.getMinBlockZ() + random.nextInt(16);
				BlockPos center = new BlockPos(x, Math.clamp(groundY(level, rule, x, z, random), level.getMinY(), level.getMaxY()), z);
				if (!patch.where().biome(level.getBiome(center))) continue;
				for (int attempt = 0; attempt < rule.tries(); attempt++) {
					int px = x + (rule.spread() == 0 ? 0 : random.nextInt(rule.spread() * 2 + 1) - rule.spread());
					int pz = z + (rule.spread() == 0 ? 0 : random.nextInt(rule.spread() * 2 + 1) - rule.spread());
					BlockPos spot = spot(level, rule, px, pz, center.getY(), random);
					if (spot == null) continue;
					BlockPos support = rule.placement() == DynamicNaturalPlacement.CAVE_CEILING ? spot.above() : spot.below();
					if (!patch.on().test(level.getBlockState(support))) continue;
					int stage = rule.randomStage() && patch.block() instanceof WorldgenBlocks.Plant plant && plant.mature() > 0
							? random.nextInt(plant.mature() + 1) : -1;
					if (patch.block().place(level, spot, level.getBlockState(spot), stage, Rotation.NONE)) done++;
				}
			}
			placed += done;
			NaturalWorldgen.STATS.count("patch", patch.definition().name(), done);
		}
		return placed;
	}

	/** The y a patch is centred on: the ground (or sea floor) for surface rules, a random cave height otherwise. */
	private static int groundY(WorldGenLevel level, DynamicPlantPatch rule, int x, int z, RandomSource random) {
		return switch (rule.placement()) {
			case SURFACE -> level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			case UNDERWATER -> level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
			case CAVE_FLOOR, CAVE_CEILING -> {
				int min = Math.max(rule.minY(), level.getMinY() + 1);
				int max = Math.min(rule.maxY(), level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 6);
				yield max <= min ? Integer.MIN_VALUE / 2 : min + random.nextInt(max - min + 1);
			}
		};
	}

	/** An empty spot of the right kind in column (x, z) near {@code centerY}, or null. */
	private static BlockPos spot(WorldGenLevel level, DynamicPlantPatch rule, int x, int z, int centerY, RandomSource random) {
		switch (rule.placement()) {
			case SURFACE -> {
				BlockPos position = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
				if (position.getY() < rule.minY() || position.getY() > rule.maxY()) return null;
				BlockState here = level.getBlockState(position);
				return here.isAir() ? position : null;
			}
			case UNDERWATER -> {
				BlockPos position = new BlockPos(x, level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z), z);
				if (position.getY() < rule.minY() || position.getY() > rule.maxY()) return null;
				BlockState here = level.getBlockState(position);
				return here.is(net.minecraft.world.level.block.Blocks.WATER) && here.getFluidState().is(Fluids.WATER)
						&& here.getFluidState().isSource() ? position : null;
			}
			case CAVE_FLOOR, CAVE_CEILING -> {
				if (centerY < level.getMinY() + 1) return null;
				boolean floor = rule.placement() == DynamicNaturalPlacement.CAVE_FLOOR;
				BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos(x, centerY, z);
				for (int step = 0; step < 12; step++) {
					if (position.getY() <= level.getMinY() || position.getY() >= level.getMaxY()) return null;
					BlockState here = level.getBlockState(position);
					BlockState next = level.getBlockState(floor ? position.below() : position.above());
					if (here.isAir() && !next.isAir() && next.getFluidState().isEmpty()) {
						if (position.getY() < rule.minY() || position.getY() > rule.maxY()) return null;
						return position.immutable();
					}
					position.move(floor ? Direction.DOWN : Direction.UP);
				}
				return null;
			}
		}
		return null;
	}

	// ---- structures

	public static int structures(WorldGenLevel level, ChunkPos chunk, String dimension, List<Structure> structures) {
		int placed = 0;
		for (Structure structure : structures) {
			if (!structure.where().dimension(dimension)) continue;
			DynamicStructureTemplate template = structure.template();
			RandomSource random = random(level.getSeed(), chunk, structure.definition().name(), 3, structure.index());
			if (random.nextInt(template.rarity()) != 0) continue;
			Rotation rotation = template.rotate() ? Rotation.getRandom(random) : Rotation.NONE;
			boolean turned = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
			int sizeX = turned ? template.sizeZ() : template.sizeX();
			int sizeZ = turned ? template.sizeX() : template.sizeZ();
			int x0 = chunk.getMinBlockX() + 8 - sizeX / 2 + random.nextInt(9) - 4;
			int z0 = chunk.getMinBlockZ() + 8 - sizeZ / 2 + random.nextInt(9) - 4;
			Integer y0 = baseY(level, template, x0, z0, sizeX, sizeZ, random);
			if (y0 == null) continue;
			BlockPos origin = new BlockPos(x0, y0, z0);
			if (!structure.where().biome(level.getBiome(origin.offset(sizeX / 2, 0, sizeZ / 2)))) continue;
			int blocks = place(level, structure, origin, rotation, random);
			if (blocks > 0) {
				placed++;
				NaturalWorldgen.STATS.count("structure", structure.definition().name() + "/" + template.id(), 1);
				NaturalWorldgen.STATS.located(structure.definition().name() + "/" + template.id(), origin);
			}
		}
		return placed;
	}

	/** The bottom layer's y where the terrain fits, or null. */
	private static Integer baseY(WorldGenLevel level, DynamicStructureTemplate template, int x0, int z0, int sizeX, int sizeZ,
			RandomSource random) {
		int[][] samples = {{0, 0}, {sizeX - 1, 0}, {0, sizeZ - 1}, {sizeX - 1, sizeZ - 1}, {sizeX / 2, sizeZ / 2}};
		switch (template.placement()) {
			case SURFACE, BURIED, UNDERWATER -> {
				int min = Integer.MAX_VALUE;
				int max = Integer.MIN_VALUE;
				boolean underwater = template.placement() == DynamicStructurePlacement.UNDERWATER;
				for (int[] sample : samples) {
					int floor = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x0 + sample[0], z0 + sample[1]);
					int surface = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x0 + sample[0], z0 + sample[1]);
					boolean wet = surface > floor;
					if (wet != underwater) return null;
					if (underwater && surface - floor < 2) return null;
					min = Math.min(min, floor);
					max = Math.max(max, floor);
				}
				if (max - min > template.maxSlope()) return null;
				int y = min - template.sink();
				return y < template.minY() || y > template.maxY() ? null : y;
			}
			case UNDERGROUND -> {
				int low = Math.max(template.minY(), level.getMinY() + 1);
				int high = Math.min(template.maxY(), level.getMaxY() - template.sizeY());
				if (high <= low) return null;
				int y = low + random.nextInt(high - low + 1);
				for (int[] sample : samples) {
					int ground = level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x0 + sample[0], z0 + sample[1]);
					if (y + template.sizeY() >= ground - 2) return null;
					for (int dy : new int[] {0, template.sizeY() - 1}) {
						BlockState state = level.getBlockState(new BlockPos(x0 + sample[0], y + dy, z0 + sample[1]));
						if (state.isAir() || !state.getFluidState().isEmpty()) return null;
					}
				}
				return y;
			}
		}
		return null;
	}

	/** Places a resolved template with its minimum corner at {@code origin}; returns the blocks written. */
	public static int place(WorldGenLevel level, Structure structure, BlockPos origin, Rotation rotation, RandomSource random) {
		DynamicStructureTemplate template = structure.template();
		WorldgenBlocks.Template resolved = structure.resolved();
		int sizeX = template.sizeX();
		int sizeZ = template.sizeZ();
		int written = 0;
		List<BlockPos> containers = new ArrayList<>();
		BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
		for (int y = 0; y < template.sizeY(); y++) {
			for (int z = 0; z < sizeZ; z++) {
				for (int x = 0; x < sizeX; x++) {
					Source source = resolved.at(template.key(x, y, z));
					if (source == null) continue;
					rotated(origin, x, y, z, sizeX, sizeZ, rotation, position);
					if (level.isOutsideBuildHeight(position)) continue;
					BlockState replaced = level.getBlockState(position);
					if (source.place(level, position, replaced, -1, rotation)) {
						written++;
						if (level.getBlockEntity(position) instanceof Container) containers.add(position.immutable());
					}
				}
			}
		}
		if (resolved.foundation() != null) {
			for (int z = 0; z < sizeZ; z++) {
				for (int x = 0; x < sizeX; x++) {
					if (template.key(x, 0, z) == 0) continue;
					rotated(origin, x, 0, z, sizeX, sizeZ, rotation, position);
					for (int depth = 1; depth <= 8; depth++) {
						position.move(Direction.DOWN);
						if (level.isOutsideBuildHeight(position)) break;
						BlockState below = level.getBlockState(position);
						if (!below.isAir() && below.getFluidState().isEmpty() && !below.canBeReplaced()) break;
						if (resolved.foundation().place(level, position, below, -1, rotation)) written++;
					}
				}
			}
		}
		for (BlockPos container : containers) {
			if (level.getBlockEntity(container) instanceof Container inventory) fill(inventory, resolved.loot(), random);
		}
		return written;
	}

	/** World position of template cell (x, y, z) after rotating the footprint about its minimum corner. */
	static void rotated(BlockPos origin, int x, int y, int z, int sizeX, int sizeZ, Rotation rotation,
			BlockPos.MutableBlockPos out) {
		int rx;
		int rz;
		switch (rotation) {
			case CLOCKWISE_90 -> {
				rx = sizeZ - 1 - z;
				rz = x;
			}
			case CLOCKWISE_180 -> {
				rx = sizeX - 1 - x;
				rz = sizeZ - 1 - z;
			}
			case COUNTERCLOCKWISE_90 -> {
				rx = z;
				rz = sizeX - 1 - x;
			}
			default -> {
				rx = x;
				rz = z;
			}
		}
		out.set(origin.getX() + rx, origin.getY() + y, origin.getZ() + rz);
	}

	private static void fill(Container inventory, List<WorldgenBlocks.Loot> loot, RandomSource random) {
		int size = inventory.getContainerSize();
		if (size == 0) return;
		for (WorldgenBlocks.Loot entry : loot) {
			if (random.nextFloat() >= entry.chance()) continue;
			int count = entry.min() + random.nextInt(entry.max() - entry.min() + 1);
			ItemStack stack = entry.prototype().copyWithCount(Math.min(count, entry.prototype().getMaxStackSize()));
			for (int attempt = 0; attempt < size * 2; attempt++) {
				int slot = random.nextInt(size);
				if (inventory.getItem(slot).isEmpty()) {
					inventory.setItem(slot, stack);
					break;
				}
			}
		}
		inventory.setChanged();
	}

	/** Grows a plant into a structure (a sapling into its tree): the bottom layer's centre at the plant. */
	static boolean growInto(WorldGenLevel level, Structure structure, BlockPos plant, RandomSource random) {
		DynamicStructureTemplate template = structure.template();
		Rotation rotation = template.rotate() ? Rotation.getRandom(random) : Rotation.NONE;
		boolean turned = rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90;
		int sizeX = turned ? template.sizeZ() : template.sizeX();
		int sizeZ = turned ? template.sizeX() : template.sizeZ();
		BlockPos origin = plant.offset(-sizeX / 2, -template.sink(), -sizeZ / 2);
		BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
		for (int y = template.sink(); y < template.sizeY(); y++) {
			for (int z = 0; z < template.sizeZ(); z++) {
				for (int x = 0; x < template.sizeX(); x++) {
					if (template.key(x, y, z) == 0) continue;
					rotated(origin, x, y, z, sizeX, sizeZ, rotation, position);
					if (position.equals(plant)) continue;
					BlockState here = level.getBlockState(position);
					if (level.isOutsideBuildHeight(position) || !here.isAir() && !here.canBeReplaced()
							&& !here.is(net.minecraft.tags.BlockTags.LEAVES)) {
						return false; // No room: stays mature, like a sapling under a roof.
					}
				}
			}
		}
		level.setBlock(plant, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
		return place(level, structure, origin, rotation, random) > 0;
	}
}
