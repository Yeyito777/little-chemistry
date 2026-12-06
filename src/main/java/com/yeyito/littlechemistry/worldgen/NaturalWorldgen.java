package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Natural world generation of inventions: the natural-form block pools, the live binding of catalog definitions to
 * them, the compiled {@link WorldgenIndex} the fixed features read, cleanup of natural blocks whose definition was
 * deleted, growth into structures, and the stats behind {@code /littlechemistry worldgen}.
 */
public final class NaturalWorldgen {
	public static final WorldgenStats STATS = new WorldgenStats();
	private static final NaturalCubeBlock[] CUBES = new NaturalCubeBlock[DynamicWorldgenSpec.SLOTS];
	private static final NaturalPlantBlock[] PLANTS = new NaturalPlantBlock[DynamicWorldgenSpec.SLOTS];
	/** Leaves of the tree plant slot n grows into ({@link DynamicTreeSpec}); bound through the plant slot. */
	private static final NaturalLeavesBlock[] LEAVES = new NaturalLeavesBlock[DynamicWorldgenSpec.SLOTS];
	private static volatile Binding binding = Binding.EMPTY;
	private static volatile @Nullable MinecraftServer server;
	/** True once the server's own catalog is bound: before that every natural block merely looks unbound. */
	private static volatile boolean catalogReady;
	private static final Set<Block> pendingSweep = new HashSet<>();
	/** Guarded by {@link #pendingSweep}. */
	private static boolean sweepRequested;
	private static final Deque<PendingChunk> pendingChunks = new ArrayDeque<>();
	/** Server thread only: chunks still to clean, worked through a few milliseconds per tick. */
	private static final Deque<SweepChunk> sweepQueue = new ArrayDeque<>();
	private static final long SWEEP_BUDGET_NANOS = 3_000_000L;
	private static int sweepReverted;
	private static int sweepChunks;
	private static int sweepTicks;
	private static long sweepNanos;

	private NaturalWorldgen() {
	}

	private record Binding(DynamicContentDefinition[] cubes, DynamicContentDefinition[] plants, WorldgenIndex index) {
		static final Binding EMPTY = new Binding(new DynamicContentDefinition[DynamicWorldgenSpec.SLOTS],
				new DynamicContentDefinition[DynamicWorldgenSpec.SLOTS], WorldgenIndex.EMPTY);
	}

	private record PendingChunk(ServerLevel level, ChunkPos chunk) {
	}

	private record SweepChunk(ServerLevel level, ChunkPos chunk, Set<Block> rebound) {
	}

	public static void register() {
		for (int slot = 0; slot < DynamicWorldgenSpec.SLOTS; slot++) {
			ResourceKey<Block> cubeKey = ResourceKey.create(Registries.BLOCK, LittleChemistry.id("natural_cube_" + slot));
			CUBES[slot] = Registry.register(BuiltInRegistries.BLOCK, cubeKey, new NaturalCubeBlock(slot,
					BlockBehaviour.Properties.of().setId(cubeKey).mapColor(MapColor.STONE).strength(3.0F, 3.0F)
							.noLootTable().sound(SoundType.STONE)));
			ResourceKey<Block> plantKey = ResourceKey.create(Registries.BLOCK, LittleChemistry.id("natural_plant_" + slot));
			PLANTS[slot] = Registry.register(BuiltInRegistries.BLOCK, plantKey, new NaturalPlantBlock(slot,
					BlockBehaviour.Properties.of().setId(plantKey).mapColor(MapColor.PLANT).noCollision().noOcclusion()
							.instabreak().randomTicks().noLootTable().sound(SoundType.GRASS)
							.pushReaction(PushReaction.POPPED)));
			ResourceKey<Block> leavesKey = ResourceKey.create(Registries.BLOCK, LittleChemistry.id("natural_leaves_" + slot));
			LEAVES[slot] = Registry.register(BuiltInRegistries.BLOCK, leavesKey, new NaturalLeavesBlock(slot,
					BlockBehaviour.Properties.of().setId(leavesKey).mapColor(MapColor.PLANT).strength(0.2F).randomTicks()
							.sound(SoundType.GRASS).noOcclusion().noLootTable()
							.isValidSpawn((state, level, position, type) -> false)
							.isSuffocating((state, level, position) -> false)
							.isViewBlocking((state, level, position, box) -> false)
							.ignitedByLava().pushReaction(PushReaction.POPPED)
							.isRedstoneConductor((state, level, position) -> false)));
		}
		Registry.register(BuiltInRegistries.FEATURE_TYPE, LittleChemistry.id("invented"), InventedFeature.CODEC);
		addFeature("invented_underground_structures", GenerationStep.Decoration.UNDERGROUND_STRUCTURES);
		addFeature("invented_surface_structures", GenerationStep.Decoration.SURFACE_STRUCTURES);
		addFeature("invented_ores", GenerationStep.Decoration.UNDERGROUND_ORES);
		addFeature("invented_underground_decoration", GenerationStep.Decoration.UNDERGROUND_DECORATION);
		addFeature("invented_vegetal_decoration", GenerationStep.Decoration.VEGETAL_DECORATION);
		ServerLifecycleEvents.SERVER_STARTING.register(started -> {
			server = started;
			catalogReady = false;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			server = null;
			catalogReady = false;
			synchronized (pendingSweep) {
				pendingSweep.clear();
				pendingChunks.clear();
				sweepRequested = false;
			}
			sweepQueue.clear();
		});
		ServerChunkEvents.CHUNK_LOAD.register(NaturalWorldgen::chunkLoaded);
		// A deletion sweeps only chunks ready to send; a border chunk that was already loaded then gets no load event
		// when a player later walks up to it, so check it again when it starts ticking.
		ServerChunkEvents.FULL_CHUNK_STATUS_CHANGE.register((level, chunk, before, after) -> {
			if (startsTicking(before, after)) chunkLoaded(level, chunk, false);
		});
		ServerTickEvents.END_SERVER_TICK.register(NaturalWorldgen::serverTick);
		NaturalSpawning.register();
		WorldgenCommands.register();
	}

	private static void addFeature(String name, GenerationStep.Decoration step) {
		BiomeModifications.addFeature(BiomeSelectors.all(), step,
				ResourceKey.create(Registries.PLACED_FEATURE, LittleChemistry.id(name)));
	}

	// ---- binding

	/** Rebinds slots and recompiles the index after every catalog change, on whichever side owns the catalog. */
	public static void rebind(List<DynamicContentDefinition> definitions) {
		Binding previous = binding;
		DynamicContentDefinition[] cubes = new DynamicContentDefinition[DynamicWorldgenSpec.SLOTS];
		DynamicContentDefinition[] plants = new DynamicContentDefinition[DynamicWorldgenSpec.SLOTS];
		for (DynamicContentDefinition definition : definitions) {
			NaturalPool pool = NaturalSlots.pool(definition);
			if (pool == NaturalPool.CUBE) cubes[definition.worldgen().slot()] = definition;
			if (pool == NaturalPool.PLANT) plants[definition.worldgen().slot()] = definition;
		}
		WorldgenIndex index = CUBES[0] == null ? WorldgenIndex.EMPTY : WorldgenIndex.build(definitions);
		binding = new Binding(cubes, plants, index);
		if (server == null) return;
		synchronized (pendingSweep) {
			if (!catalogReady) {
				// First catalog of this server: sweep loaded chunks for blocks of inventions deleted while it was down.
				catalogReady = true;
				sweepRequested = true;
				return;
			}
			for (int slot = 0; slot < DynamicWorldgenSpec.SLOTS; slot++) {
				if (changed(previous.cubes()[slot], cubes[slot])) pendingSweep.add(CUBES[slot]);
				if (changed(previous.plants()[slot], plants[slot])) {
					pendingSweep.add(PLANTS[slot]);
					pendingSweep.add(LEAVES[slot]);
				}
			}
			if (!pendingSweep.isEmpty()) sweepRequested = true;
		}
	}

	private static boolean changed(@Nullable DynamicContentDefinition before, @Nullable DynamicContentDefinition after) {
		return before != null && (after == null || !after.name().equals(before.name()));
	}

	public static void clear() {
		binding = Binding.EMPTY;
	}

	static @Nullable MinecraftServer server() {
		return server;
	}

	public static WorldgenIndex index() {
		return binding.index();
	}

	public static @Nullable DynamicContentDefinition definition(NaturalPool pool, int slot) {
		if (slot < 0 || slot >= DynamicWorldgenSpec.SLOTS) return null;
		return pool == NaturalPool.CUBE ? binding.cubes()[slot] : binding.plants()[slot];
	}

	public static NaturalCubeBlock cube(int slot) {
		return CUBES[slot];
	}

	public static NaturalPlantBlock plant(int slot) {
		return PLANTS[slot];
	}

	public static NaturalLeavesBlock leaves(int slot) {
		return LEAVES[slot];
	}

	/**
	 * Planting a growing invention's item puts its natural plant at stage 0 instead of a carrier block, so it grows.
	 * Null when the definition is not a growing plant bound to a slot.
	 */
	public static @Nullable BlockState plantingState(@Nullable DynamicContentDefinition definition,
			net.minecraft.world.item.context.BlockPlaceContext context) {
		if (definition == null || definition.worldgen() == null || definition.worldgen().growth() == null) return null;
		int slot = definition.worldgen().slot();
		DynamicContentDefinition bound = slot < 0 ? null : binding.plants()[slot];
		if (bound == null || !bound.name().equals(definition.name())) return null;
		return plant(slot).getStateForPlacement(context);
	}

	/** Light of a natural block's state: its definition's light level (read through the block-state light mixin). */
	public static int lightEmission(Block block, int original) {
		DynamicContentDefinition definition = block instanceof NaturalCubeBlock cube ? cube.definition()
				: block instanceof NaturalPlantBlock plant ? plant.definition() : null;
		return definition == null || definition.block() == null ? original : definition.block().lightLevel();
	}

	/** Whether a natural plant may stand on {@code support}: its growth soil, else its patches' ground. */
	static boolean plantSupports(int slot, BlockState support, BlockGetter level, BlockPos supportPosition) {
		if (support.isAir() || !support.getFluidState().isEmpty() && !support.isSolid()) return false;
		Predicate<BlockState> rule = binding.index().plantSupport().get(slot);
		if (rule != null) return rule.test(support);
		return support.isFaceSturdy(level, supportPosition, net.minecraft.core.Direction.UP);
	}

	/** A mature plant becomes its structure (a sapling into its tree) if there is room. */
	static void growInto(ServerLevel level, BlockPos plant, DynamicContentDefinition definition, String structure,
			RandomSource random) {
		growIntoChecked(level, plant, definition, structure, random);
	}

	/** {@link #growInto}, saying whether the structure was placed. */
	static boolean growIntoChecked(ServerLevel level, BlockPos plant, DynamicContentDefinition definition, String structure,
			RandomSource random) {
		WorldgenIndex.Structure compiled = binding.index().structure(definition.name(), structure);
		return compiled != null && WorldgenPlacer.growInto(level, compiled, plant, random);
	}

	// ---- cleanup of natural blocks whose definition is gone

	private static boolean unbound(BlockState state) {
		Block block = state.getBlock();
		if (block instanceof NaturalCubeBlock cube) return cube.definition() == null;
		if (block instanceof NaturalPlantBlock plant) return plant.definition() == null;
		if (block instanceof NaturalLeavesBlock leaves) return leaves.definition() == null;
		return false;
	}

	/** Whether a chunk just became visible to players (block ticking), the point it must hold no unbound blocks. */
	static boolean startsTicking(FullChunkStatus before, FullChunkStatus after) {
		return !before.isOrAfter(FullChunkStatus.BLOCK_TICKING) && after.isOrAfter(FullChunkStatus.BLOCK_TICKING);
	}

	private static void chunkLoaded(ServerLevel level, LevelChunk chunk, boolean generated) {
		if (!catalogReady || generated) return;
		for (LevelChunkSection section : chunk.getSections()) {
			if (section != null && !section.hasOnlyAir() && section.maybeHas(NaturalWorldgen::unbound)) {
				synchronized (pendingSweep) {
					pendingChunks.add(new PendingChunk(level, chunk.getPos()));
				}
				return;
			}
		}
	}

	private static void serverTick(MinecraftServer running) {
		List<PendingChunk> chunks;
		Set<Block> rebound;
		boolean sweep;
		synchronized (pendingSweep) {
			sweep = sweepRequested;
			sweepRequested = false;
			rebound = Set.copyOf(pendingSweep);
			pendingSweep.clear();
			chunks = new ArrayList<>(pendingChunks);
			pendingChunks.clear();
		}
		// Freshly loaded chunks first (players are near them), then the sweep of everything that was loaded.
		for (PendingChunk pending : chunks) sweepQueue.addFirst(new SweepChunk(pending.level(), pending.chunk(), Set.of()));
		if (sweep) sweepAll(running, rebound);
		if (sweepQueue.isEmpty()) return;
		long started = System.nanoTime();
		do {
			SweepChunk next = sweepQueue.pollFirst();
			LevelChunk chunk = next.level().getChunkSource().getChunkNow(next.chunk().x(), next.chunk().z());
			if (chunk != null) sweepReverted += revertUnbound(next.level(), chunk, next.rebound());
			sweepChunks++;
		} while (!sweepQueue.isEmpty() && System.nanoTime() - started < SWEEP_BUDGET_NANOS);
		sweepNanos += System.nanoTime() - started;
		sweepTicks++;
		if (sweepQueue.isEmpty()) {
			if (sweepReverted > 0) {
				LittleChemistry.LOGGER.info("Reverted {} natural blocks of deleted inventions in {} chunks ({} ms over {} ticks)",
						sweepReverted, sweepChunks, sweepNanos / 1_000_000, sweepTicks);
			}
			sweepReverted = 0;
			sweepChunks = 0;
			sweepTicks = 0;
			sweepNanos = 0;
		}
	}

	/**
	 * Queues every loaded chunk to revert unbound natural blocks and every block of {@code rebound} slots; the tick
	 * works through the queue a few milliseconds at a time so a deletion never stalls the server.
	 */
	private static void sweepAll(MinecraftServer running, Set<Block> rebound) {
		for (ServerLevel level : running.getAllLevels()) {
			List<LevelChunk> loaded = new ArrayList<>();
			level.getChunkSource().chunkMap.forEachReadyToSendChunk(loaded::add);
			for (LevelChunk chunk : loaded) sweepQueue.addLast(new SweepChunk(level, chunk.getPos(), rebound));
		}
	}

	/**
	 * Turns unbound natural blocks (and blocks of {@code rebound} slots, whose invention changed) back into what they
	 * replaced (cubes) or air/water (plants).
	 */
	static int revertUnbound(ServerLevel level, LevelChunk chunk, Set<Block> rebound) {
		int reverted = 0;
		LevelChunkSection[] sections = chunk.getSections();
		BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
		Predicate<BlockState> stale = state -> unbound(state) || rebound.contains(state.getBlock());
		for (int index = 0; index < sections.length; index++) {
			LevelChunkSection section = sections[index];
			if (section == null || section.hasOnlyAir() || !section.maybeHas(stale)) continue;
			int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
			for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
				BlockState state = section.getBlockState(x, y, z);
				if (!stale.test(state)) continue;
				BlockState replacement = state.getBlock() instanceof NaturalCubeBlock
						? state.getValue(NaturalCubeBlock.BASE).revert()
						: state.getValue(BlockStateProperties.WATERLOGGED) ? net.minecraft.world.level.block.Blocks.WATER.defaultBlockState()
						: net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
				position.set(chunk.getPos().getMinBlockX() + x, baseY + y, chunk.getPos().getMinBlockZ() + z);
				level.setBlock(position, replacement, Block.UPDATE_CLIENTS);
				reverted++;
			}
		}
		return reverted;
	}
}
