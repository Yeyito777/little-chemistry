package com.yeyito.littlechemistry.ladder;

import com.yeyito.littlechemistry.transport.Transport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * A coal-fired dynamo: a furnace firebox turning a copper-wound drum. Burns any furnace fuel (fed by hand or by
 * hoppers) into charge for cables; it idles, keeping its fuel, while its buffer is full.
 */
public final class CoalDynamoBlock extends Block implements EntityBlock {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty LIT = BlockStateProperties.LIT;

	public CoalDynamoBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, LIT);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos position, BlockState state) {
		return new CoalDynamoBlockEntity(position, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state,
			BlockEntityType<T> type) {
		if (level.isClientSide() || type != PowerBlocks.DYNAMO_ENTITY) return null;
		return (tickLevel, position, blockState, entity) -> ((CoalDynamoBlockEntity) entity).serverTick(
				(ServerLevel) tickLevel, position, blockState);
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos position,
			Player player, InteractionHand hand, BlockHitResult hit) {
		if (!(level.getBlockEntity(position) instanceof CoalDynamoBlockEntity dynamo) || !dynamo.isFuel(stack)) {
			return InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		int added = dynamo.addFuel(stack, player.hasInfiniteMaterials());
		if (added == 0) {
			player.sendOverlayMessage(Component.literal("The dynamo's firebox is full"));
		} else {
			level.playSound(null, position, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.4F, 1.4F);
			player.sendOverlayMessage(Component.literal(dynamo.status()));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos position, Player player,
			BlockHitResult hit) {
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		if (level.getBlockEntity(position) instanceof CoalDynamoBlockEntity dynamo) {
			player.sendOverlayMessage(Component.literal(dynamo.status()));
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos position, RandomSource random) {
		if (!state.getValue(LIT)) return;
		Direction facing = state.getValue(FACING);
		double x = position.getX() + 0.5 + facing.getStepX() * 0.52 + (random.nextDouble() - 0.5) * 0.5;
		double z = position.getZ() + 0.5 + facing.getStepZ() * 0.52 + (random.nextDouble() - 0.5) * 0.5;
		double y = position.getY() + random.nextDouble() * 5.0 / 16.0;
		level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0, 0);
		if (random.nextInt(4) == 0) level.addParticle(ParticleTypes.FLAME, x, y, z, 0, 0, 0);
		if (random.nextInt(40) == 0) {
			level.playLocalSound(position.getX() + 0.5, position.getY(), position.getZ() + 0.5,
					SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.8F, 0.8F, false);
		}
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos position, BlockState oldState, boolean movedByPiston) {
		super.onPlace(state, level, position, oldState, movedByPiston);
		if (level instanceof ServerLevel server && !oldState.is(this)) Transport.blockChanged(server, position);
	}

	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos position,
			boolean movedByPiston) {
		Transport.blockChanged(level, position);
		super.affectNeighborsAfterRemoval(state, level, position, movedByPiston);
	}
}
