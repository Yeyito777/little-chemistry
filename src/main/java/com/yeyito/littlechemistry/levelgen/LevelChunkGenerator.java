package com.yeyito.littlechemistry.levelgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicWorldgenAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.Container;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * The chunk generator of a realm with GENERATED terrain: each chunk is the realm's {@link LevelGenerator} output
 * written straight into the chunk's sections (block entities for containers and generated carriers, heightmaps
 * updated), spawn markers become entities, and the biomes come from {@link LevelBiomeSource}.
 */
public final class LevelChunkGenerator extends ChunkGenerator {
	public static final MapCodec<LevelChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
			Codec.STRING.fieldOf("realm").forGetter(generator -> generator.handle.realm),
			LevelBiomeSource.CODEC.fieldOf("biome_source").forGetter(generator -> generator.biomes),
			Codec.LONG.fieldOf("seed").forGetter(generator -> generator.handle.seed),
			Codec.INT.fieldOf("min_y").forGetter(generator -> generator.handle.minY),
			Codec.INT.fieldOf("height").forGetter(generator -> generator.handle.height),
			Codec.STRING.fieldOf("platform").forGetter(generator -> generator.handle.platform)
	).apply(instance, LevelChunkGenerator::new));

	final LevelGenerators.Handle handle;
	private final LevelBiomeSource biomes;

	private LevelChunkGenerator(String realm, LevelBiomeSource biomes, long seed, int minY, int height, String platform) {
		super(biomes);
		this.biomes = biomes;
		this.handle = LevelGenerators.handle(realm, seed, minY, height, platform);
	}

	/** The generator of realm {@code realm} over its biome carriers. */
	public static LevelChunkGenerator create(String realm, List<Holder<Biome>> biomes, List<Integer> weights, long seed,
			int minY, int height, String platform) {
		return new LevelChunkGenerator(realm, new LevelBiomeSource(realm, biomes, weights, seed), seed, minY, height, platform);
	}

	public String realm() {
		return handle.realm;
	}

	@Override
	protected MapCodec<? extends ChunkGenerator> codec() {
		return CODEC;
	}

	@Override
	public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState randomState,
			StructureManager structureManager, BiomeManager biomeManager, @Nullable WorldGenRegion carverBiomeRegion,
			Set<Holder<Biome>> possibleBiomes) {
		int chunkX = chunk.getPos().x(), chunkZ = chunk.getPos().z();
		LevelCanvas canvas = handle.generate(chunkX, chunkZ);
		if (canvas == null) {
			// No generator at all (the realm's content is gone or never loaded): a stone floor.
			BlockState stone = Blocks.STONE.defaultBlockState();
			int y = Math.max(chunk.getMinY(), handle.minY);
			LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
			Heightmap floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
			Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
			for (int x = 0; x < 16; x++) {
				for (int z = 0; z < 16; z++) {
					section.setBlockState(x, SectionPos.sectionRelative(y), z, stone, false);
					floor.update(x, y, z, stone);
					surface.update(x, y, z, stone);
				}
			}
			return CompletableFuture.completedFuture(chunk);
		}
		write(canvas, chunk);
		LevelSpawns.pending(handle, chunkX, chunkZ, canvas.markers);
		return CompletableFuture.completedFuture(chunk);
	}

	/** Writes a canvas into a proto chunk (level heights outside the chunk's are dropped). */
	static void write(LevelCanvas canvas, ChunkAccess chunk) {
		LevelBinding binding = canvas.binding();
		LevelBlock[] palette = binding.palette.all();
		Heightmap floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
		Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
		int fromY = Math.max(binding.minY, chunk.getMinY());
		int toY = Math.min(binding.minY + canvas.height() - 1, chunk.getMaxY());
		BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
		int baseX = chunk.getPos().getMinBlockX(), baseZ = chunk.getPos().getMinBlockZ();
		for (int y = fromY; y <= toY; y++) {
			int ly = y - binding.minY;
			LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(y));
			int sy = SectionPos.sectionRelative(y);
			for (int z = 0; z < 16; z++) {
				for (int x = 0; x < 16; x++) {
					int id = canvas.idAt(x, ly, z);
					if (id <= LevelPalette.AIR) continue;
					if (id >= palette.length) palette = binding.palette.all();
					LevelBlock block = palette[id];
					BlockState state = block.state;
					if (state.isAir()) continue;
					section.setBlockState(x, sy, z, state, false);
					floor.update(x, y, z, state);
					surface.update(x, y, z, state);
					if (state.hasBlockEntity() && state.getBlock() instanceof EntityBlock entityBlock) {
						position.set(baseX + x, y, baseZ + z);
						BlockEntity blockEntity = entityBlock.newBlockEntity(position.immutable(), state);
						if (blockEntity != null) {
							if (block.carrier != null && blockEntity instanceof DynamicBlockEntity carrier) {
								DynamicWorldgenAccess.initializeBlock(carrier, LevelHost.id(block.carrier));
							}
							chunk.setBlockEntity(blockEntity);
						}
					}
				}
			}
		}
		for (LevelCanvas.Container container : canvas.containers) {
			if (container.y() < fromY || container.y() > toY) continue;
			BlockEntity blockEntity = chunk.getBlockEntity(new BlockPos(container.x(), container.y(), container.z()));
			long seed = LevelNoise.hash(binding.seed, 0x100D, container.x(), container.y(), container.z());
			if (container.table() != null && blockEntity instanceof RandomizableContainer randomizable) {
				randomizable.setLootTable(LevelLoots.table(container.table()), seed);
			} else if (container.loot() != null && blockEntity instanceof Container inventory) {
				try {
					LevelLoots.fill(inventory, container.loot(), seed, DynamicContentCatalog.find(binding.name));
				} catch (RuntimeException invalid) {
					LevelGenerators.LOGGER.warn("Level {}: container loot at {}, {}, {} failed: {}", binding.name, container.x(),
							container.y(), container.z(), invalid.getMessage());
				}
			}
		}
	}

	@Override
	public void spawnOriginalMobs(WorldGenRegion region) {
		LevelSpawns.spawn(handle, region);
	}

	@Override
	public int getSpawnHeight(LevelHeightAccessor heightAccessor) {
		return handle.minY + 1;
	}

	@Override
	public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor heightAccessor, RandomState randomState) {
		LevelBinding bound = handle.current();
		if (bound == null) return handle.minY + 1;
		return LevelSummaries.top(bound, x, z) + 1;
	}

	@Override
	public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor heightAccessor, RandomState randomState) {
		BlockState[] states = new BlockState[heightAccessor.getHeight()];
		java.util.Arrays.fill(states, Blocks.AIR.defaultBlockState());
		LevelCanvas canvas = handle.generate(x >> 4, z >> 4);
		if (canvas != null) {
			for (int index = 0; index < states.length; index++) {
				int y = heightAccessor.getMinY() + index;
				int ly = y - handle.minY;
				if (ly < 0 || ly >= canvas.height()) continue;
				int id = canvas.idAt(x & 15, ly, z & 15);
				if (id > LevelPalette.AIR) states[index] = canvas.binding().palette.byId(id).state;
			}
		}
		return new NoiseColumn(heightAccessor.getMinY(), states);
	}

	@Override
	public void addDebugScreenInfo(List<String> result, RandomState randomState, BlockPos feetPos, SamplerContext samplerContext) {
		LevelStats stats = handle.stats();
		result.add("Level generator: " + (stats == null ? "none" : stats.describe()));
	}

	@Override
	public int getMinY() {
		return handle.minY;
	}

	@Override
	public int getGenDepth() {
		return handle.height;
	}

	@Override
	public int getSeaLevel() {
		return handle.minY;
	}
}
