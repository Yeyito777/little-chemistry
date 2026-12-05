package com.yeyito.littlechemistry.fluid;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The fixed pool of fluid carriers: for each of {@link DynamicFluidSpec#SLOTS} slots a source fluid, a flowing fluid,
 * and a liquid block, registered at bootstrap like water and lava. The catalog binds generated fluid definitions to
 * slots; a slot with no definition behaves as an inert fluid that removes itself.
 */
public final class DynamicFluids {
	/** Every carrier fluid; entities accumulate its current like water's. */
	public static final TagKey<Fluid> TAG = TagKey.create(Registries.FLUID, LittleChemistry.id("generated"));
	private static final DynamicFluid.Source[] SOURCES = new DynamicFluid.Source[DynamicFluidSpec.SLOTS];
	private static final DynamicFluid.Flowing[] FLOWING = new DynamicFluid.Flowing[DynamicFluidSpec.SLOTS];
	private static final DynamicLiquidBlock[] BLOCKS = new DynamicLiquidBlock[DynamicFluidSpec.SLOTS];
	private static volatile Binding binding = new Binding(new DynamicContentDefinition[DynamicFluidSpec.SLOTS], Map.of());

	private DynamicFluids() {
	}

	public static void register() {
		for (int slot = 0; slot < DynamicFluidSpec.SLOTS; slot++) {
			FLOWING[slot] = Registry.register(BuiltInRegistries.FLUID, LittleChemistry.id("fluid_" + slot + "_flowing"),
					new DynamicFluid.Flowing(slot));
			SOURCES[slot] = Registry.register(BuiltInRegistries.FLUID, LittleChemistry.id("fluid_" + slot),
					new DynamicFluid.Source(slot));
			ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, LittleChemistry.id("fluid_" + slot));
			BLOCKS[slot] = Registry.register(BuiltInRegistries.BLOCK, key, new DynamicLiquidBlock(slot, SOURCES[slot],
					BlockBehaviour.Properties.of()
							.setId(key)
							.mapColor(MapColor.WATER)
							.replaceable()
							.noCollision()
							.randomTicks()
							.strength(100.0F)
							.pushReaction(PushReaction.POPPED)
							.noLootTable()
							.liquid()
							.sound(SoundType.EMPTY)));
		}
	}

	public static DynamicFluid.Source source(int slot) {
		return SOURCES[slot];
	}

	public static DynamicFluid.Flowing flowing(int slot) {
		return FLOWING[slot];
	}

	public static DynamicLiquidBlock block(int slot) {
		return BLOCKS[slot];
	}

	/** Rebinds slots after every catalog change, on whichever side owns the catalog. */
	public static void rebind(List<DynamicContentDefinition> definitions) {
		DynamicContentDefinition[] bySlot = new DynamicContentDefinition[DynamicFluidSpec.SLOTS];
		Map<String, Integer> slotByName = new HashMap<>();
		for (DynamicContentDefinition definition : definitions) {
			if (definition.fluid() == null) continue;
			int slot = definition.fluid().slot();
			if (slot < 0 || slot >= bySlot.length) continue;
			bySlot[slot] = definition;
			slotByName.put(definition.name(), slot);
		}
		binding = new Binding(bySlot, Map.copyOf(slotByName));
	}

	public static @Nullable DynamicContentDefinition definition(int slot) {
		return slot < 0 || slot >= DynamicFluidSpec.SLOTS ? null : binding.bySlot()[slot];
	}

	public static @Nullable DynamicFluidSpec spec(int slot) {
		DynamicContentDefinition definition = definition(slot);
		return definition == null ? null : definition.fluid();
	}

	/** The carrier slot of a fluid, or -1 for any other fluid. */
	public static int slotOf(Fluid fluid) {
		return fluid instanceof DynamicFluid dynamic ? dynamic.slot() : -1;
	}

	public static @Nullable DynamicContentDefinition definition(FluidState state) {
		return definition(slotOf(state.getType()));
	}

	/** The name contact rules use for a fluid: water, lava, a generated fluid's content name, or its registry path. */
	public static String contactName(FluidState state) {
		if (state.is(FluidTags.WATER)) return "water";
		if (state.is(FluidTags.LAVA)) return "lava";
		DynamicContentDefinition definition = definition(state);
		if (definition != null) return definition.name();
		return BuiltInRegistries.FLUID.getKey(state.getType()).getPath();
	}

	/** kg/m3 for layering: water 1000, lava 3100, generated fluids their spec, other fluids as water. */
	public static int density(Fluid fluid) {
		if (fluid instanceof DynamicFluid dynamic) {
			DynamicFluidSpec spec = spec(dynamic.slot());
			return spec == null ? 1 : spec.density();
		}
		if (fluid.defaultFluidState().isEmpty()) return 0;
		if (fluid.is(FluidTags.LAVA)) return DynamicFluidSpec.LAVA_DENSITY;
		return DynamicFluidSpec.WATER_DENSITY;
	}

	/** Light emitted by a carrier block's state (read through the block-state light mixin). */
	public static int lightEmission(int slot) {
		DynamicFluidSpec spec = spec(slot);
		return spec == null ? 0 : spec.lightLevel();
	}

	/** Removes every loaded block of the given carriers, e.g. after their fluid definitions were deleted. */
	public static int removeLoaded(MinecraftServer server, Collection<Integer> slots) {
		Set<Block> blocks = new HashSet<>();
		for (int slot : slots) if (slot >= 0 && slot < BLOCKS.length) blocks.add(BLOCKS[slot]);
		if (blocks.isEmpty()) return 0;
		int removed = 0;
		BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
		for (ServerLevel level : server.getAllLevels()) {
			for (LevelChunk chunk : loadedChunks(level)) {
				LevelChunkSection[] sections = chunk.getSections();
				for (int index = 0; index < sections.length; index++) {
					LevelChunkSection section = sections[index];
					if (section == null || section.hasOnlyAir()
							|| !section.maybeHas(state -> blocks.contains(state.getBlock()))) continue;
					int baseY = chunk.getSectionYFromSectionIndex(index) << 4;
					for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
						BlockState state = section.getBlockState(x, y, z);
						if (!blocks.contains(state.getBlock())) continue;
						position.set(chunk.getPos().getMinBlockX() + x, baseY + y, chunk.getPos().getMinBlockZ() + z);
						level.setBlock(position, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
						removed++;
					}
				}
			}
		}
		return removed;
	}

	private static Iterable<LevelChunk> loadedChunks(ServerLevel level) {
		List<LevelChunk> chunks = new java.util.ArrayList<>();
		level.getChunkSource().chunkMap.forEachReadyToSendChunk(chunks::add);
		return chunks;
	}

	private record Binding(DynamicContentDefinition[] bySlot, Map<String, Integer> slotByName) {
	}
}
