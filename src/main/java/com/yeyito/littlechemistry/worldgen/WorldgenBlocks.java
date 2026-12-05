package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicWorldgenAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** How each kind of block a natural occurrence names is put into a world-generation region. */
public final class WorldgenBlocks {
	private WorldgenBlocks() {
	}

	/** Something placeable at one position. */
	public sealed interface Source permits Cube, Plant, Carrier, Vanilla {
		/**
		 * Places at {@code position}, which currently holds {@code replaced}; {@code stage} is a growth stage for plants
		 * (-1 = mature). Returns false if nothing was placed.
		 */
		boolean place(WorldGenLevel level, BlockPos position, BlockState replaced, int stage, Rotation rotation);

		/** The state written for previews and checks (mature plants, unrotated). */
		BlockState preview();
	}

	/** Natural form of a full-cube generated block, remembering what it replaced. */
	public record Cube(NaturalCubeBlock block) implements Source {
		@Override
		public boolean place(WorldGenLevel level, BlockPos position, BlockState replaced, int stage, Rotation rotation) {
			return level.setBlock(position, block.defaultBlockState().setValue(NaturalCubeBlock.BASE, NaturalBase.of(replaced)),
					Block.UPDATE_CLIENTS);
		}

		@Override
		public BlockState preview() {
			return block.defaultBlockState();
		}
	}

	/** Natural form of a cross-shaped generated block; waterlogged when placed into water. */
	public record Plant(NaturalPlantBlock block, int mature) implements Source {
		@Override
		public boolean place(WorldGenLevel level, BlockPos position, BlockState replaced, int stage, Rotation rotation) {
			boolean water = replaced.getFluidState().is(Fluids.WATER) && replaced.getFluidState().isSource();
			return level.setBlock(position, block.stage(stage < 0 ? mature : Math.min(stage, mature))
					.setValue(NaturalPlantBlock.WATERLOGGED, water), Block.UPDATE_CLIENTS);
		}

		@Override
		public BlockState preview() {
			return block.stage(mature);
		}
	}

	/** An ordinary generated block: the carrier block with its block entity bound to the content. */
	public record Carrier(DynamicContentDefinition definition, BlockState state) implements Source {
		@Override
		public boolean place(WorldGenLevel level, BlockPos position, BlockState replaced, int stage, Rotation rotation) {
			BlockState rotated = definition.block().directional() ? state.rotate(rotation) : state;
			if (!level.setBlock(position, rotated, Block.UPDATE_CLIENTS)) return false;
			if (level.getBlockEntity(position) instanceof DynamicBlockEntity blockEntity) {
				DynamicWorldgenAccess.initializeBlock(blockEntity, LittleChemistry.id(definition.name()));
				return true;
			}
			return false;
		}

		@Override
		public BlockState preview() {
			return state;
		}
	}

	/** Any registered block state; {@code container} marks block entities that hold items (filled from loot). */
	public record Vanilla(BlockState state) implements Source {
		@Override
		public boolean place(WorldGenLevel level, BlockPos position, BlockState replaced, int stage, Rotation rotation) {
			BlockState placed = state.rotate(rotation);
			var waterlogged = net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;
			if (placed.hasProperty(waterlogged)) {
				placed = placed.setValue(waterlogged,
						replaced.getFluidState().is(Fluids.WATER) && replaced.getFluidState().isSource());
			}
			return level.setBlock(position, placed, Block.UPDATE_CLIENTS);
		}

		@Override
		public BlockState preview() {
			return state;
		}
	}

	/** How a generated block definition is placed: its natural form when it has one, else the carrier. */
	public static Source source(DynamicContentDefinition definition) {
		if (definition.type() != DynamicContentType.BLOCK || definition.block() == null) {
			throw new IllegalArgumentException(definition.name() + " is not a block");
		}
		if (definition.block().assembly() != null) {
			throw new IllegalArgumentException(definition.name() + " is a multi-block assembly and cannot be placed naturally");
		}
		NaturalPool pool = NaturalSlots.pool(definition);
		if (pool == NaturalPool.CUBE) return new Cube(NaturalWorldgen.cube(definition.worldgen().slot()));
		if (pool == NaturalPool.PLANT) {
			DynamicGrowthSpec growth = definition.worldgen().growth();
			return new Plant(NaturalWorldgen.plant(definition.worldgen().slot()), growth == null ? 0 : growth.stages().size());
		}
		BlockState state = DynamicContentObjects.BLOCK.defaultBlockState()
				.setValue(DynamicCarrierBlock.LIGHT_LEVEL, definition.block().lightLevel())
				.setValue(DynamicCarrierBlock.MATERIAL, definition.block().material());
		return new Carrier(definition, state);
	}

	/** A palette, foundation, and loot resolved against the registries and catalog. */
	public record Template(Map<Character, Source> palette, @Nullable Source foundation, List<Loot> loot) {
		public @Nullable Source at(char key) {
			return key == 0 ? null : palette.get(key);
		}
	}

	public record Loot(ItemStack prototype, int min, int max, float chance) {
	}

	static Template template(DynamicContentDefinition owner, DynamicStructureTemplate template,
			Map<String, DynamicContentDefinition> catalog) {
		Map<Character, Source> palette = new HashMap<>();
		template.palette().forEach((key, value) -> palette.put(key.charAt(0), resolveBlock(owner, value, catalog)));
		Source foundation = template.foundation() == null ? null : resolveBlock(owner, template.foundation(), catalog);
		List<Loot> loot = new ArrayList<>();
		for (DynamicStructureLoot entry : template.loot()) {
			loot.add(new Loot(resolveItem(owner, entry.item(), catalog), entry.min(), entry.max(), entry.chance()));
		}
		return new Template(Map.copyOf(palette), foundation, List.copyOf(loot));
	}

	static Source resolveBlock(DynamicContentDefinition owner, String reference, Map<String, DynamicContentDefinition> catalog) {
		if (reference.equals("self")) return source(owner);
		if (reference.startsWith("content:")) {
			DynamicContentDefinition target = catalog.get(reference.substring("content:".length()));
			if (target == null) throw new IllegalArgumentException("generated block " + reference + " does not exist");
			return source(target);
		}
		return new Vanilla(WorldgenRefs.state(reference));
	}

	static ItemStack resolveItem(DynamicContentDefinition owner, String reference, Map<String, DynamicContentDefinition> catalog) {
		if (reference.equals("self")) return DynamicContentObjects.createStack(owner);
		if (reference.startsWith("content:")) {
			DynamicContentDefinition target = catalog.get(reference.substring("content:".length()));
			if (target == null) throw new IllegalArgumentException("generated content " + reference + " does not exist");
			return DynamicContentObjects.createStack(target);
		}
		return new ItemStack(WorldgenRefs.item(reference));
	}
}
