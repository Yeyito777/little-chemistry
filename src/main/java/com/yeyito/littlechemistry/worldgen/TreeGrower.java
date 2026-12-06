package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Grows a plant's {@link DynamicTreeSpec} into the world: trunk, its own leaves, and their first fruit. */
public final class TreeGrower {
	private TreeGrower() {
	}

	/** The tree a definition's growth declares, or null. */
	public static @Nullable DynamicTreeSpec tree(@Nullable DynamicContentDefinition definition) {
		if (definition == null || definition.worldgen() == null || definition.worldgen().growth() == null) return null;
		return definition.worldgen().growth().tree();
	}

	/**
	 * Replaces the plant at {@code base} with the definition's tree if every planned position is free (air, plants,
	 * leaves); returns false (the plant stays) when there is no room or the trunk block cannot be resolved.
	 */
	public static boolean grow(ServerLevel level, BlockPos base, DynamicContentDefinition definition, DynamicTreeSpec tree,
			RandomSource random) {
		int slot = definition.worldgen().slot();
		if (slot < 0) return false;
		WorldgenBlocks.Source trunk = trunk(tree.trunk());
		if (trunk == null) return false;
		List<TreeShape.Part> parts = TreeShape.plan(tree, random);
		BlockPos.MutableBlockPos position = new BlockPos.MutableBlockPos();
		for (TreeShape.Part part : parts) {
			position.setWithOffset(base, part.x(), part.y(), part.z());
			if (position.equals(base)) continue;
			if (level.isOutsideBuildHeight(position)) return false;
			BlockState here = level.getBlockState(position);
			if (!here.isAir() && !here.canBeReplaced() && !here.is(BlockTags.LEAVES)) return false;
		}
		BlockState below = level.getBlockState(base.below());
		if (below.is(BlockTags.DIRT) && !below.is(Blocks.DIRT) || below.is(Blocks.FARMLAND)) {
			level.setBlock(base.below(), Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		level.setBlock(base, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
		boolean decays = trunk.preview().is(BlockTags.PREVENTS_NEARBY_LEAF_DECAY);
		NaturalLeavesBlock leaves = NaturalWorldgen.leaves(slot);
		DynamicFruitSpec fruit = tree.fruit();
		for (TreeShape.Part part : parts) {
			if (!part.log()) continue;
			position.setWithOffset(base, part.x(), part.y(), part.z());
			trunk.place(level, position, level.getBlockState(position), -1, Rotation.NONE);
		}
		for (TreeShape.Part part : parts) {
			if (part.log()) continue;
			position.setWithOffset(base, part.x(), part.y(), part.z());
			BlockState replaced = level.getBlockState(position);
			if (replaced.is(BlockTags.LEAVES) && !(replaced.getBlock() instanceof NaturalLeavesBlock)) continue;
			int stage = fruit != null && random.nextFloat() < fruit.bearing() ? 1 + random.nextInt(2) : 0;
			level.setBlock(position, leaves.defaultBlockState()
					.setValue(LeavesBlock.DISTANCE, Math.clamp(part.distance(), 1, 7))
					.setValue(LeavesBlock.PERSISTENT, !decays)
					.setValue(LeavesBlock.WATERLOGGED, replaced.getFluidState().is(Fluids.WATER) && replaced.getFluidState().isSource())
					.setValue(NaturalLeavesBlock.FRUIT, stage), Block.UPDATE_CLIENTS);
		}
		return true;
	}

	/** The trunk block: a block state or {@code content:<name>}; null (logged) when it no longer resolves. */
	static WorldgenBlocks.@Nullable Source trunk(String reference) {
		try {
			if (reference.startsWith("content:")) {
				DynamicContentDefinition target = DynamicContentCatalog.find(reference.substring("content:".length()));
				return target == null ? null : WorldgenBlocks.source(target);
			}
			return new WorldgenBlocks.Vanilla(WorldgenRefs.state(reference));
		} catch (RuntimeException invalid) {
			LittleChemistry.LOGGER.warn("Tree trunk {} cannot be placed: {}", reference, invalid.getMessage());
			return null;
		}
	}

	/** Freshly picked fruit: {@code minCount..maxCount} of the fruit item, or nothing if it no longer exists. */
	public static List<ItemStack> fruit(DynamicFruitSpec fruit, RandomSource random) {
		ItemStack prototype = fruitPrototype(fruit.item());
		if (prototype.isEmpty()) return List.of();
		int count = fruit.minCount() + random.nextInt(fruit.maxCount() - fruit.minCount() + 1);
		List<ItemStack> stacks = new ArrayList<>();
		stacks.add(prototype.copyWithCount(count));
		return stacks;
	}

	static ItemStack fruitPrototype(String reference) {
		try {
			if (reference.startsWith("content:")) {
				DynamicContentDefinition target = DynamicContentCatalog.find(reference.substring("content:".length()));
				return target == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(target);
			}
			return new ItemStack(WorldgenRefs.item(reference));
		} catch (RuntimeException invalid) {
			return ItemStack.EMPTY;
		}
	}
}
