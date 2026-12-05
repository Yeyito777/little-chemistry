package com.yeyito.littlechemistry.fluid;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicFluidContext;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicFluidContact;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.content.DynamicFluidTemperature;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.redstone.Orientation;
import org.jspecify.annotations.Nullable;

/** The liquid block of one fluid carrier slot. */
public final class DynamicLiquidBlock extends LiquidBlock {
	private final int slot;

	public DynamicLiquidBlock(int slot, FlowingFluid fluid, Properties properties) {
		super(fluid, properties);
		this.slot = slot;
	}

	public int slot() {
		return slot;
	}

	/** Filling an empty bucket gives the generated bucket of this fluid. */
	@Override
	public ItemStack pickupBlock(@Nullable LivingEntity user, LevelAccessor level, BlockPos pos, BlockState state) {
		DynamicContentDefinition definition = DynamicFluids.definition(slot);
		if (state.getValue(LEVEL) != 0 || definition == null) return ItemStack.EMPTY;
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL_IMMEDIATE);
		return DynamicContentObjects.createStack(definition);
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		DynamicFluidSpec spec = DynamicFluids.spec(slot);
		return spec != null && spec.temperature() != DynamicFluidTemperature.HOT && spec.damage() <= 0.0F;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
		if (level instanceof ServerLevel serverLevel && react(serverLevel, pos, state)) return;
		super.onPlace(state, level, pos, oldState, movedByPiston);
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
			@Nullable Orientation orientation, boolean movedByPiston) {
		if (level instanceof ServerLevel serverLevel && react(serverLevel, pos, state)) return;
		super.neighborChanged(state, level, pos, block, orientation, movedByPiston);
	}

	/**
	 * Contact with another fluid above or beside this block (like lava meeting water): the definition's declarative
	 * rule first, then its {@code FluidContactBehavior}. Returns true when this block was replaced.
	 */
	private boolean react(ServerLevel level, BlockPos pos, BlockState state) {
		DynamicContentDefinition definition = DynamicFluids.definition(slot);
		if (definition == null) {
			level.scheduleTick(pos, state.getFluidState().getType(), 1);
			return false;
		}
		FluidState self = state.getFluidState();
		for (Direction direction : POSSIBLE_FLOW_DIRECTIONS) {
			BlockPos otherPos = pos.relative(direction.getOpposite());
			FluidState other = level.getFluidState(otherPos);
			if (other.isEmpty() || other.getType().isSame(self.getType())) continue;
			DynamicFluidContact contact = definition.fluid().contact(DynamicFluids.contactName(other));
			BlockState result = null;
			if (contact != null) {
				Block block = contact.result(self.isSource());
				if (block != null) result = block.defaultBlockState();
				else continue;
			} else {
				result = DynamicBehaviorRegistry.fluidContact(
						new DynamicFluidContext(level, pos.immutable(), self, definition), otherPos.immutable(), other);
				if (!level.getBlockState(pos).is(this)) return true; // The behavior replaced this block itself.
			}
			if (result == null) continue;
			level.setBlockAndUpdate(pos, result);
			if (definition.fluid().temperature() == DynamicFluidTemperature.HOT) {
				level.levelEvent(1501, pos, 0);
			} else {
				level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.4F, 1.4F);
			}
			return true;
		}
		return false;
	}
}
