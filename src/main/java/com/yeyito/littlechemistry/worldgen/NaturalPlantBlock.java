package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicWorldgenAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Natural form of a generated cross-shaped block: flowers, mushrooms, and growing plants. {@link #STAGE} picks one of the
 * slot's eight reserved sprites; a plant with a {@link DynamicGrowthSpec} advances on random ticks and bone meal, young
 * stages drop the block item (its seed), and the mature stage drops the block's drop table.
 */
public final class NaturalPlantBlock extends Block implements BonemealableBlock, SimpleWaterloggedBlock {
	public static final int STAGES = 8;
	public static final IntegerProperty STAGE = IntegerProperty.create("stage", 0, STAGES - 1);
	public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
	private static final VoxelShape[] SHAPES = Block.boxes(STAGES - 1, stage -> Block.column(12.0, 0.0, 4 + stage * 1.5));
	private final int slot;

	public NaturalPlantBlock(int slot, Properties properties) {
		super(properties);
		this.slot = slot;
		registerDefaultState(stateDefinition.any().setValue(STAGE, 0).setValue(WATERLOGGED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(STAGE, WATERLOGGED);
	}

	public int slot() {
		return slot;
	}

	public @Nullable DynamicContentDefinition definition() {
		return NaturalWorldgen.definition(NaturalPool.PLANT, slot);
	}

	/** Index of the mature stage for the bound definition (0 for plants that do not grow). */
	public int matureStage() {
		DynamicContentDefinition definition = definition();
		DynamicGrowthSpec growth = definition == null || definition.worldgen() == null ? null : definition.worldgen().growth();
		return growth == null ? 0 : growth.stages().size();
	}

	public BlockState stage(int stage) {
		return defaultBlockState().setValue(STAGE, Math.clamp(stage, 0, STAGES - 1));
	}

	@Override
	public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
		boolean water = context.getLevel().getFluidState(context.getClickedPos()).is(Fluids.WATER);
		return defaultBlockState().setValue(WATERLOGGED, water);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos position, CollisionContext context) {
		int mature = Math.max(1, matureStage());
		int stage = Math.min(state.getValue(STAGE), mature);
		return SHAPES[Math.round(stage * (STAGES - 1F) / mature)];
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos position) {
		BlockPos below = position.below();
		return NaturalWorldgen.plantSupports(slot, level.getBlockState(below), level, below);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos position,
			Direction direction, BlockPos neighbourPosition, BlockState neighbourState, RandomSource random) {
		if (state.getValue(WATERLOGGED)) ticks.scheduleTick(position, Fluids.WATER, Fluids.WATER.getTickDelay(level));
		if (direction == Direction.DOWN && !canSurvive(state, level, position)) {
			return state.getValue(WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
		}
		return super.updateShape(state, level, ticks, position, direction, neighbourPosition, neighbourState, random);
	}

	@Override
	protected FluidState getFluidState(BlockState state) {
		return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos position, RandomSource random) {
		DynamicContentDefinition definition = definition();
		DynamicGrowthSpec growth = definition == null || definition.worldgen() == null ? null : definition.worldgen().growth();
		if (growth == null) return;
		if (state.getValue(STAGE) >= growth.stages().size() && !growth.growsOn()
				&& !DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.PLANT_GROWTH)) return;
		if (level.getRawBrightness(position.above(), 0) < growth.minLight()) return;
		if (random.nextDouble() >= growth.chancePerRandomTick()) return;
		grow(level, position, state, definition, growth, 1, random, DynamicPlantGrowth.Cause.RANDOM_TICK);
	}

	/**
	 * One growth step: the behavior's {@code plantGrow} may take it over; otherwise a young plant advances and a mature
	 * one grows into its tree or structure.
	 */
	private void grow(ServerLevel level, BlockPos position, BlockState state, DynamicContentDefinition definition,
			DynamicGrowthSpec growth, int stages, RandomSource random, DynamicPlantGrowth.Cause cause) {
		int mature = growth.stages().size();
		int stage = state.getValue(STAGE);
		DynamicPlantGrowth.Event event = stage >= mature ? DynamicPlantGrowth.Event.MATURE : DynamicPlantGrowth.Event.STAGE;
		if (DynamicBehaviorRegistry.plantGrow(definition, new DynamicPlantGrowth(level, position, state, random,
				definition, event, cause, null))) return;
		if (!level.getBlockState(position).is(this)) return;
		if (stage >= mature) {
			if (growth.tree() != null) TreeGrower.grow(level, position, definition, growth.tree(), random);
			else if (growth.matureStructure() != null) {
				NaturalWorldgen.growInto(level, position, definition, growth.matureStructure(), random);
			}
			return;
		}
		level.setBlock(position, state.setValue(STAGE, Math.min(mature, stage + stages)), Block.UPDATE_CLIENTS);
	}

	@Override
	public boolean isValidBonemealTarget(LevelReader level, BlockPos position, BlockState state, BonemealSource source) {
		DynamicContentDefinition definition = definition();
		DynamicGrowthSpec growth = definition == null || definition.worldgen() == null ? null : definition.worldgen().growth();
		return growth != null && growth.bonemeal()
				&& (state.getValue(STAGE) < growth.stages().size() || growth.growsOn());
	}

	@Override
	public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos position, BlockState state, BonemealSource source) {
		return true;
	}

	@Override
	public void performBonemeal(ServerLevel level, RandomSource random, BlockPos position, BlockState state, BonemealSource source) {
		DynamicContentDefinition definition = definition();
		DynamicGrowthSpec growth = definition == null || definition.worldgen() == null ? null : definition.worldgen().growth();
		if (growth == null) return;
		if (state.getValue(STAGE) >= growth.stages().size() && random.nextFloat() >= 0.45F) return; // Saplings: 45% per use.
		grow(level, position, state, definition, growth, 1 + random.nextInt(2), random, DynamicPlantGrowth.Cause.BONEMEAL);
	}

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos position) {
		return NaturalBlockRules.destroyProgress(definition(), state, player);
	}

	@Override
	protected SoundType getSoundType(BlockState state) {
		SoundType sound = NaturalBlockRules.sound(definition());
		return sound == null ? super.getSoundType(state) : sound;
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		DynamicContentDefinition definition = definition();
		if (definition == null) return List.of();
		if (state.getValue(STAGE) < matureStage()) return List.of(DynamicContentObjects.createStack(definition));
		return DynamicWorldgenAccess.drops(definition, params);
	}

	@Override
	public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos position, BlockState state,
			@Nullable BlockEntity blockEntity, ItemStack destroyedWith) {
		DynamicContentDefinition definition = definition();
		if (NaturalBlockRules.harvests(definition, destroyedWith)) {
			super.playerDestroy(level, player, position, state, blockEntity, destroyedWith);
		}
		NaturalBlockRules.broken(definition, level, player, position, state, destroyedWith);
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos position, BlockState state, boolean includeData) {
		DynamicContentDefinition definition = definition();
		return definition == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(definition);
	}
}
