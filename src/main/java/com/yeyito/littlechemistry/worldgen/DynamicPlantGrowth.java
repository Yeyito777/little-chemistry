package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One growth step of this content's natural plant or of its tree's leaves, handed to
 * {@link com.yeyito.littlechemistry.behavior.PlantGrowthBehavior#plantGrow}. Server side; positions are absolute.
 */
public final class DynamicPlantGrowth {
	/** What is about to happen. */
	public enum Event {
		/** A young plant is about to advance (default: the next stage). */
		STAGE,
		/** A mature plant gets another step (default: grow into its tree or structure; nothing for plain crops). */
		MATURE,
		/** A bearing leaf's fruit is about to ripen a stage (default: the next fruit stage). */
		FRUIT,
		/** A player uses a leaf with ripe fruit (default: drop the fruit and flower again). */
		HARVEST
	}

	/** Why. */
	public enum Cause { RANDOM_TICK, BONEMEAL, PLAYER }

	private final ServerLevel level;
	private final BlockPos position;
	private final BlockState state;
	private final RandomSource random;
	private final DynamicContentDefinition definition;
	private final Event event;
	private final Cause cause;
	private final @Nullable ServerPlayer player;

	public DynamicPlantGrowth(ServerLevel level, BlockPos position, BlockState state, RandomSource random,
			DynamicContentDefinition definition, Event event, Cause cause, @Nullable ServerPlayer player) {
		this.level = level;
		this.position = position.immutable();
		this.state = state;
		this.random = random;
		this.definition = definition;
		this.event = event;
		this.cause = cause;
		this.player = player;
	}

	public ServerLevel level() { return level; }
	public BlockPos position() { return position; }
	public BlockState state() { return state; }
	public RandomSource random() { return random; }
	public DynamicContentDefinition definition() { return definition; }
	public Event event() { return event; }
	public Cause cause() { return cause; }
	/** The player for HARVEST (and bone meal from a player's hand when known), else null. */
	public @Nullable ServerPlayer player() { return player; }

	/** Plant stage (STAGE, MATURE) or fruit stage 1-3 (FRUIT, HARVEST; 3 is ripe). */
	public int stage() {
		if (state.getBlock() instanceof NaturalLeavesBlock) return state.getValue(NaturalLeavesBlock.FRUIT);
		return state.hasProperty(NaturalPlantBlock.STAGE) ? state.getValue(NaturalPlantBlock.STAGE) : 0;
	}

	/** Index of the mature plant stage (the number of young stages). */
	public int matureStage() {
		DynamicGrowthSpec growth = definition.worldgen() == null ? null : definition.worldgen().growth();
		return growth == null ? 0 : growth.stages().size();
	}

	/** Grows the declared tree with the plant at {@link #position()} as its base; false if no room or no tree. */
	public boolean growTree() {
		return growTree(position);
	}

	/** Grows the declared tree on {@code base} (replacing a plant or air there); false if no room or no tree. */
	public boolean growTree(BlockPos base) {
		DynamicTreeSpec tree = TreeGrower.tree(definition);
		return tree != null && TreeGrower.grow(level, base, definition, tree, random);
	}

	/** Replaces the plant with one of this definition's SURFACE structures, if there is room. */
	public boolean growStructure(String structureId) {
		return NaturalWorldgen.growIntoChecked(level, position, definition, structureId, random);
	}

	/** Sets this plant's stage (0..mature). */
	public void setStage(int stage) {
		BlockState here = level.getBlockState(position);
		if (here.getBlock() instanceof NaturalPlantBlock) {
			level.setBlock(position, here.setValue(NaturalPlantBlock.STAGE, Math.clamp(stage, 0, matureStage())),
					Block.UPDATE_CLIENTS);
		}
	}

	/** Sets this leaf's fruit stage (0 bears nothing, 1-3 ripening, 3 ripe). */
	public void setFruit(int stage) {
		BlockState here = level.getBlockState(position);
		if (here.getBlock() instanceof NaturalLeavesBlock) {
			level.setBlock(position, here.setValue(NaturalLeavesBlock.FRUIT, Math.clamp(stage, 0, DynamicFruitSpec.RIPE)),
					Block.UPDATE_CLIENTS);
		}
	}

	/** Places another of this plant at {@code at} (air or replaceable plants, on its soil), e.g. spreading mushrooms. */
	public boolean placePlant(BlockPos at, int stage) {
		int slot = definition.worldgen() == null ? -1 : definition.worldgen().slot();
		if (slot < 0 || level.isOutsideBuildHeight(at)) return false;
		BlockState here = level.getBlockState(at);
		if (!here.isAir() && !here.canBeReplaced()) return false;
		BlockState plant = NaturalWorldgen.plant(slot).stage(Math.clamp(stage, 0, matureStage()))
				.setValue(NaturalPlantBlock.WATERLOGGED, here.getFluidState().is(Fluids.WATER) && here.getFluidState().isSource());
		if (!plant.canSurvive(level, at)) return false;
		return level.setBlock(at, plant, Block.UPDATE_ALL);
	}

	/** Places one of this tree's own leaves at {@code at} (air or replaceable), persistent, with a fruit stage 0-3. */
	public boolean placeLeaves(BlockPos at, int fruitStage) {
		int slot = definition.worldgen() == null ? -1 : definition.worldgen().slot();
		if (slot < 0 || TreeGrower.tree(definition) == null || level.isOutsideBuildHeight(at)) return false;
		BlockState here = level.getBlockState(at);
		if (!here.isAir() && !here.canBeReplaced()) return false;
		return level.setBlock(at, NaturalWorldgen.leaves(slot).defaultBlockState().setValue(LeavesBlock.PERSISTENT, true)
				.setValue(NaturalLeavesBlock.FRUIT, Math.clamp(fruitStage, 0, DynamicFruitSpec.RIPE)), Block.UPDATE_ALL);
	}

	/** Freshly picked fruit per the tree's fruit spec (empty without fruit). */
	public List<ItemStack> fruit() {
		DynamicTreeSpec tree = TreeGrower.tree(definition);
		return tree == null || tree.fruit() == null ? List.of() : TreeGrower.fruit(tree.fruit(), random);
	}

	/** Removes the plant or leaf (air, or water if it was waterlogged). */
	public void remove() {
		BlockState here = level.getBlockState(position);
		boolean water = here.getFluidState().is(Fluids.WATER);
		level.setBlock(position, water ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
	}
}
