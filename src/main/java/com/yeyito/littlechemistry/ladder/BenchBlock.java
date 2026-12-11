package com.yeyito.littlechemistry.ladder;

import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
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
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.BlockHitResult;
import org.jspecify.annotations.Nullable;

/**
 * A ladder bench: a crafting grid (the same shared grid, Make Recipe, and recipes as the crafting table) that makes
 * deeper things faster, paid in charge from cables. The assembler also crafts by itself, fed by hoppers.
 */
public final class BenchBlock extends Block implements EntityBlock {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	private final LadderTier tier;

	public BenchBlock(LadderTier tier, Properties properties) {
		super(properties);
		this.tier = tier;
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
	}

	public LadderTier tier() {
		return tier;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING);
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
		return new BenchBlockEntity(position, state);
	}

	@Override
	public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state,
			BlockEntityType<T> type) {
		if (level.isClientSide() || type != LadderBlocks.BENCH_ENTITY) return null;
		return (tickLevel, position, blockState, entity) -> ((BenchBlockEntity) entity).serverTick(
				(ServerLevel) tickLevel);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos position, Player player,
			BlockHitResult hit) {
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		if (tier.automated() && player.isSecondaryUseActive()
				&& level.getBlockEntity(position) instanceof BenchBlockEntity bench) {
			int given = bench.giveOutput(player);
			player.sendOverlayMessage(Component.literal(given == 0 ? "The assembler's output is empty"
					: "Took " + given + " items from the assembler"));
			return InteractionResult.SUCCESS;
		}
		player.openMenu(state.getMenuProvider(level, position));
		return InteractionResult.SUCCESS;
	}

	@Override
	protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos position) {
		return new SimpleMenuProvider((containerId, inventory, player) -> new CraftingMenu(containerId, inventory,
				ContainerLevelAccess.create(level, position)), Component.translatable(getDescriptionId()));
	}

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos position) {
		if (level instanceof ServerLevel serverLevel) {
			AiCraftingManager manager = AiCraftingManager.active();
			if (manager != null && manager.isLocked(serverLevel, position)) return 0;
		}
		return super.getDestroyProgress(state, player, level, position);
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos position, BlockState oldState, boolean movedByPiston) {
		super.onPlace(state, level, position, oldState, movedByPiston);
		if (level instanceof ServerLevel server && !oldState.is(this)) {
			com.yeyito.littlechemistry.transport.Transport.blockChanged(server, position);
		}
	}

	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos position,
			boolean movedByPiston) {
		com.yeyito.littlechemistry.transport.Transport.blockChanged(level, position);
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager != null) manager.tableRemoved(level, position);
		super.affectNeighborsAfterRemoval(state, level, position, movedByPiston);
	}
}
