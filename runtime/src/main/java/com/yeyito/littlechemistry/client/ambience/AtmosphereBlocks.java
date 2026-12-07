package com.yeyito.littlechemistry.client.ambience;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/**
 * Finds blocks of a kind near the listener for atmosphere conditions and AT_BLOCK stingers. Sections whose palette
 * cannot hold a match are skipped without reading a block, so a scan of a 16-block radius usually reads few or none.
 */
final class AtmosphereBlocks {
	/** Ways to tell which generated content a block at a position is (carrier block entities, natural blocks, pools). */
	static final List<BiFunction<Level, BlockPos, @Nullable String>> CONTENT_RESOLVERS = new CopyOnWriteArrayList<>();

	private AtmosphereBlocks() {
	}

	/** A compiled list of block references. */
	static final class Matcher implements Predicate<BlockState> {
		private final Set<Block> blocks = new HashSet<>();
		private final List<TagKey<Block>> tags = new ArrayList<>();
		private final Set<String> contents = new HashSet<>();

		Matcher(List<String> references) {
			for (String reference : references) {
				if (reference.startsWith("content:")) {
					contents.add(reference.substring(8));
				} else if (reference.startsWith("#")) {
					Identifier id = Identifier.tryParse(reference.substring(1));
					if (id != null) tags.add(TagKey.create(Registries.BLOCK, id));
				} else {
					Identifier id = Identifier.tryParse(reference);
					if (id != null) BuiltInRegistries.BLOCK.getOptional(id).ifPresent(blocks::add);
				}
			}
		}

		/** Whether a state may match (palette test; content blocks still need {@link #matches}). */
		@Override
		public boolean test(BlockState state) {
			if (blocks.contains(state.getBlock())) return true;
			for (TagKey<Block> tag : tags) if (state.is(tag)) return true;
			return !contents.isEmpty() && maybeContent(state);
		}

		boolean matches(Level level, BlockPos pos, BlockState state) {
			if (blocks.contains(state.getBlock())) return true;
			for (TagKey<Block> tag : tags) if (state.is(tag)) return true;
			if (contents.isEmpty() || !maybeContent(state)) return false;
			String name = contentAt(level, pos, state);
			return name != null && contents.contains(name);
		}
	}

	static boolean maybeContent(BlockState state) {
		if (DynamicContentObjects.BLOCK != null && state.is(DynamicContentObjects.BLOCK)) return true;
		Block block = state.getBlock();
		return block instanceof com.yeyito.littlechemistry.worldgen.NaturalCubeBlock
				|| block instanceof com.yeyito.littlechemistry.worldgen.NaturalPlantBlock
				|| !CONTENT_RESOLVERS.isEmpty() && BuiltInRegistries.BLOCK.getKey(block).getNamespace()
						.equals(com.yeyito.littlechemistry.ambience.Atmospheres.NAMESPACE);
	}

	static @Nullable String contentAt(Level level, BlockPos pos, BlockState state) {
		if (DynamicContentObjects.BLOCK != null && state.is(DynamicContentObjects.BLOCK)) {
			return level.getBlockEntity(pos) instanceof DynamicBlockEntity entity && entity.contentId() != null
					? entity.contentId().getPath() : null;
		}
		if (state.getBlock() instanceof com.yeyito.littlechemistry.worldgen.NaturalCubeBlock cube) {
			return cube.definition() == null ? null : cube.definition().name();
		}
		if (state.getBlock() instanceof com.yeyito.littlechemistry.worldgen.NaturalPlantBlock plant) {
			return plant.definition() == null ? null : plant.definition().name();
		}
		for (BiFunction<Level, BlockPos, String> resolver : CONTENT_RESOLVERS) {
			String name = resolver.apply(level, pos);
			if (name != null) return name;
		}
		return null;
	}

	/** Statistics of the last scans, for the perf log. */
	static long scans, sectionsRead, blocksRead, scanNanos;

	/**
	 * Scans the cube of {@code radius} around {@code center}. With {@code random} null returns the first match found;
	 * otherwise a uniformly random match (reservoir sampling). Null when there is none.
	 */
	static @Nullable BlockPos find(Level level, BlockPos center, int radius, Matcher matcher, @Nullable SplittableRandom random) {
		long started = System.nanoTime();
		scans++;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		BlockPos chosen = null;
		int seen = 0;
		int minX = center.getX() - radius, maxX = center.getX() + radius;
		int minY = Math.max(level.getMinY(), center.getY() - radius), maxY = Math.min(level.getMaxY(), center.getY() + radius);
		int minZ = center.getZ() - radius, maxZ = center.getZ() + radius;
		outer:
		for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
			for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) {
				LevelChunk chunk = level.getChunkSource() instanceof net.minecraft.client.multiplayer.ClientChunkCache cache
						? cache.getChunk(cx, cz, ChunkStatus.FULL, false) : null;
				if (chunk == null) continue;
				for (int sy = minY >> 4; sy <= maxY >> 4; sy++) {
					int index = level.getSectionIndexFromSectionY(sy);
					if (index < 0 || index >= chunk.getSections().length) continue;
					LevelChunkSection section = chunk.getSection(index);
					if (section.hasOnlyAir() || !section.maybeHas(matcher)) continue;
					sectionsRead++;
					int x0 = Math.max(minX, cx << 4), x1 = Math.min(maxX, (cx << 4) + 15);
					int y0 = Math.max(minY, sy << 4), y1 = Math.min(maxY, (sy << 4) + 15);
					int z0 = Math.max(minZ, cz << 4), z1 = Math.min(maxZ, (cz << 4) + 15);
					for (int y = y0; y <= y1; y++) {
						for (int z = z0; z <= z1; z++) {
							for (int x = x0; x <= x1; x++) {
								BlockState state = section.getBlockState(x & 15, y & 15, z & 15);
								blocksRead++;
								if (!matcher.test(state)) continue;
								cursor.set(x, y, z);
								if (!matcher.matches(level, cursor, state)) continue;
								if (random == null) {
									chosen = cursor.immutable();
									break outer;
								}
								seen++;
								if (random.nextInt(seen) == 0) chosen = cursor.immutable();
							}
						}
					}
				}
			}
		}
		scanNanos += System.nanoTime() - started;
		return chosen;
	}
}
