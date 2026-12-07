package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BonemealSource;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.sounds.AmbientLeavesBlockSoundPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * The leaves of a generated tree ({@link DynamicTreeSpec}): one per natural plant slot, bound to that slot's sapling, so a
 * sapling grows real leaves with its own texture that decay like vanilla leaves when the trunk is a log. {@link #FRUIT}
 * picks one of four reserved sprites: 0 bears nothing, 1-3 show the fruit ripening; ripe leaves are picked by using
 * them and flower again.
 */
public final class NaturalLeavesBlock extends LeavesBlock implements BonemealableBlock {
	public static final IntegerProperty FRUIT = IntegerProperty.create("fruit", 0, DynamicFruitSpec.RIPE);
	/** Chance a broken or decayed leaf drops the sapling, like oak leaves. */
	private static final float SAPLING_CHANCE = 0.05F;
	private final int slot;

	public NaturalLeavesBlock(int slot, Properties properties) {
		super(AmbientLeavesBlockSoundPlayer.noAmbientSound(), properties);
		this.slot = slot;
		registerDefaultState(stateDefinition.any().setValue(DISTANCE, DECAY_DISTANCE).setValue(PERSISTENT, false)
				.setValue(WATERLOGGED, false).setValue(FRUIT, 0));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(FRUIT);
	}

	public int slot() {
		return slot;
	}

	/** The sapling this slot's leaves belong to, while it still declares a tree. */
	public @Nullable DynamicContentDefinition definition() {
		DynamicContentDefinition definition = NaturalWorldgen.definition(NaturalPool.PLANT, slot);
		return TreeGrower.tree(definition) == null ? null : definition;
	}

	private @Nullable DynamicFruitSpec fruitSpec(@Nullable DynamicContentDefinition definition) {
		DynamicTreeSpec tree = TreeGrower.tree(definition);
		return tree == null ? null : tree.fruit();
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		int fruit = state.getValue(FRUIT);
		return super.isRandomlyTicking(state) || fruit > 0 && fruit < DynamicFruitSpec.RIPE;
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos position, RandomSource random) {
		super.randomTick(state, level, position, random);
		int fruit = state.getValue(FRUIT);
		if (fruit <= 0 || fruit >= DynamicFruitSpec.RIPE || !level.getBlockState(position).is(this)) return;
		DynamicContentDefinition definition = definition();
		DynamicFruitSpec spec = fruitSpec(definition);
		if (spec == null || random.nextDouble() >= spec.chancePerRandomTick()) return;
		ripen(level, position, state, definition, DynamicPlantGrowth.Cause.RANDOM_TICK, random);
	}

	private void ripen(ServerLevel level, BlockPos position, BlockState state, DynamicContentDefinition definition,
			DynamicPlantGrowth.Cause cause, RandomSource random) {
		DynamicPlantGrowth growth = new DynamicPlantGrowth(level, position, state, random, definition,
				DynamicPlantGrowth.Event.FRUIT, cause, null);
		if (DynamicBehaviorRegistry.plantGrow(definition, growth)) return;
		level.setBlock(position, state.setValue(FRUIT, Math.min(DynamicFruitSpec.RIPE, state.getValue(FRUIT) + 1)),
				Block.UPDATE_CLIENTS);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos position, Player player,
			BlockHitResult hit) {
		if (state.getValue(FRUIT) != DynamicFruitSpec.RIPE) return InteractionResult.PASS;
		if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
		DynamicContentDefinition definition = definition();
		DynamicFruitSpec spec = fruitSpec(definition);
		if (spec == null) return InteractionResult.PASS;
		DynamicPlantGrowth growth = new DynamicPlantGrowth(server, position, state, server.getRandom(), definition,
				DynamicPlantGrowth.Event.HARVEST, DynamicPlantGrowth.Cause.PLAYER, player instanceof ServerPlayer sp ? sp : null);
		if (!DynamicBehaviorRegistry.plantGrow(definition, growth)) {
			for (ItemStack stack : TreeGrower.fruit(spec, server.getRandom())) popResource(server, position, stack);
			server.playSound(null, position, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 1.0F,
					0.8F + server.getRandom().nextFloat() * 0.4F);
			BlockState now = server.getBlockState(position);
			if (now.is(this)) server.setBlock(position, now.setValue(FRUIT, 1), Block.UPDATE_CLIENTS);
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	@Override
	public boolean isValidBonemealTarget(LevelReader level, BlockPos position, BlockState state, BonemealSource source) {
		int fruit = state.getValue(FRUIT);
		return fruit > 0 && fruit < DynamicFruitSpec.RIPE && fruitSpec(definition()) != null;
	}

	@Override
	public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos position, BlockState state, BonemealSource source) {
		return true;
	}

	@Override
	public void performBonemeal(ServerLevel level, RandomSource random, BlockPos position, BlockState state, BonemealSource source) {
		DynamicContentDefinition definition = definition();
		if (fruitSpec(definition) == null) return;
		ripen(level, position, state, definition, DynamicPlantGrowth.Cause.BONEMEAL, random);
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		DynamicContentDefinition definition = definition();
		if (definition == null) return List.of();
		RandomSource random = params.getLevel().getRandom();
		List<ItemStack> drops = new ArrayList<>();
		if (random.nextFloat() < SAPLING_CHANCE) drops.add(DynamicContentObjects.createStack(definition));
		DynamicFruitSpec spec = fruitSpec(definition);
		if (spec != null && state.getValue(FRUIT) == DynamicFruitSpec.RIPE) drops.addAll(TreeGrower.fruit(spec, random));
		return drops;
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos position, BlockState state, boolean includeData) {
		DynamicContentDefinition definition = definition();
		return definition == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(definition);
	}
}
