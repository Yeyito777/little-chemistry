package com.yeyito.littlechemistry.ladder;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.transport.DynamicTransportMedium;
import com.yeyito.littlechemistry.transport.DynamicTransportSpec;
import com.yeyito.littlechemistry.transport.Transport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A hand-made copper cable: an energy conduit of the engine's networks (a {@link
 * com.yeyito.littlechemistry.transport.HostConduit}), so it joins dynamos, benches and any generated machine, battery
 * or cable. It draws itself joined to whatever carries charge beside it.
 */
public final class CopperCableBlock extends Block {
	/** Charge per tick a run of copper cable carries: enough for a few powered workbenches, not a factory. */
	public static final long RATE = 64;
	private static final VoxelShape CORE = Block.box(5, 5, 5, 11, 11, 11);
	private static final VoxelShape[] ARMS = new VoxelShape[6];
	private static final VoxelShape[] SHAPES = new VoxelShape[64];

	static {
		for (Direction direction : Direction.values()) {
			double x0 = direction.getStepX() < 0 ? 0 : direction.getStepX() > 0 ? 11 : 5;
			double x1 = direction.getStepX() < 0 ? 5 : direction.getStepX() > 0 ? 16 : 11;
			double y0 = direction.getStepY() < 0 ? 0 : direction.getStepY() > 0 ? 11 : 5;
			double y1 = direction.getStepY() < 0 ? 5 : direction.getStepY() > 0 ? 16 : 11;
			double z0 = direction.getStepZ() < 0 ? 0 : direction.getStepZ() > 0 ? 11 : 5;
			double z1 = direction.getStepZ() < 0 ? 5 : direction.getStepZ() > 0 ? 16 : 11;
			ARMS[direction.ordinal()] = Block.box(x0, y0, z0, x1, y1, z1);
		}
		for (int mask = 0; mask < 64; mask++) {
			VoxelShape shape = CORE;
			for (Direction direction : Direction.values()) {
				if ((mask & (1 << direction.ordinal())) != 0) shape = Shapes.or(shape, ARMS[direction.ordinal()]);
			}
			SHAPES[mask] = shape.optimize();
		}
	}

	public CopperCableBlock(Properties properties) {
		super(properties);
		BlockState state = stateDefinition.any();
		for (BooleanProperty property : PipeBlock.PROPERTY_BY_DIRECTION.values()) state = state.setValue(property, false);
		registerDefaultState(state);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST, PipeBlock.UP, PipeBlock.DOWN);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = defaultBlockState();
		for (Direction direction : Direction.values()) {
			state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(direction),
					joins(context.getLevel(), context.getClickedPos().relative(direction)));
		}
		return state;
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos position,
			Direction direction, BlockPos neighbourPosition, BlockState neighbourState, RandomSource random) {
		return state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(direction), joins(level, neighbourPosition));
	}

	/** Whether the cable draws an arm to that block: another cable, a charge-carrying LC block, or a generated one. */
	static boolean joins(BlockGetter level, BlockPos position) {
		Block block = level.getBlockState(position).getBlock();
		if (block instanceof CopperCableBlock || block instanceof BenchBlock || block instanceof CoalDynamoBlock) return true;
		if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity generated) || generated.contentId() == null) {
			return false;
		}
		DynamicContentDefinition definition = DynamicContentCatalog.find(generated.contentId());
		DynamicTransportSpec spec = definition == null ? null : definition.transport();
		if (spec == null) return false;
		return spec.energy() != null
				|| spec.conduit() != null && spec.conduit().medium() == DynamicTransportMedium.ENERGY;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos position, CollisionContext context) {
		int mask = 0;
		for (Direction direction : Direction.values()) {
			if (state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(direction))) mask |= 1 << direction.ordinal();
		}
		return SHAPES[mask];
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
