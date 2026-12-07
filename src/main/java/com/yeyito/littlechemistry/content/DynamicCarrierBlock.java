package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.particle.DynamicParticleOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.AttachFace;
import com.mojang.math.OctahedralGroup;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import java.util.List;

public final class DynamicCarrierBlock extends Block implements EntityBlock, SimpleWaterloggedBlock {
	public static final IntegerProperty LIGHT_LEVEL = IntegerProperty.create("light_level", 0, 15);
	public static final IntegerProperty ASSEMBLY_VARIANT = IntegerProperty.create(
			"assembly_variant", 0, DynamicBlockAssembly.MAX_VARIANTS - 1);
	public static final EnumProperty<DynamicMaterial> MATERIAL = EnumProperty.create("material", DynamicMaterial.class);
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	/** Fully covered by opaque faces: blocks light like stone. Otherwise light passes like glass. */
	public static final BooleanProperty OPAQUE = BooleanProperty.create("opaque");
	public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
	/** Floor, wall, or ceiling attachment of blocks with placement rules; wall blocks face out of the wall. */
	public static final EnumProperty<AttachFace> ATTACH_FACE = BlockStateProperties.ATTACH_FACE;

	public DynamicCarrierBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any()
				.setValue(LIGHT_LEVEL, 0)
				.setValue(ASSEMBLY_VARIANT, 0)
				.setValue(MATERIAL, DynamicMaterial.STONE)
				.setValue(FACING, Direction.NORTH)
				.setValue(OPAQUE, false)
				.setValue(WATERLOGGED, false)
				.setValue(ATTACH_FACE, AttachFace.FLOOR));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(LIGHT_LEVEL, ASSEMBLY_VARIANT, MATERIAL, FACING, OPAQUE, WATERLOGGED, ATTACH_FACE);
	}

	/** Water fills the rest of a waterlogged generated block's cell, like stairs, fences, or chests underwater. */
	@Override
	protected FluidState getFluidState(BlockState state) {
		return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
	}

	/** Blocks whose collision is not a full cube hold water; full cubes displace it like stone or glass. */
	@Override
	public boolean canPlaceLiquid(LivingEntity user, BlockGetter level, BlockPos position, BlockState state, Fluid fluid) {
		return waterloggable(definition(level, position), state, level, position)
				&& SimpleWaterloggedBlock.super.canPlaceLiquid(user, level, position, state, fluid);
	}

	static boolean waterloggable(DynamicContentDefinition definition, BlockState state, BlockGetter level,
			BlockPos position) {
		if (definition == null || definition.block() == null || state.getValue(OPAQUE)) return false;
		return !Block.isShapeFullBlock(collisionShape(definition, state, level, position));
	}

	/**
	 * One carrier serves every generated block, so light blocking rides on {@link #OPAQUE}: opaque blocks cast shadows
	 * and stop skylight like stone (grass dies beneath them, beacons stop), the rest let it through like glass.
	 */
	@Override
	protected int getLightDampening(BlockState state) {
		return state.getValue(OPAQUE) ? 15 : state.getValue(WATERLOGGED) ? 1 : 0;
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return !state.getValue(OPAQUE) && state.getFluidState().isEmpty();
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
		return new DynamicBlockEntity(position, state);
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state,
			BlockEntityType<T> type) {
		if (level.isClientSide() || type != DynamicContentObjects.BLOCK_ENTITY_TYPE) return null;
		return (serverLevel, position, blockState, blockEntity) -> DynamicBlockEntity.serverTick(
				(ServerLevel) serverLevel, position, blockState, (DynamicBlockEntity) blockEntity);
	}

	/**
	 * Chunk-meshed: the client's baked model ({@code BakedBlockModel}) draws each placed block's static look into the
	 * section mesh from its block entity's render data; only moving or glowing layers stay on the block-entity renderer.
	 */
	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	/**
	 * A block covered on every side by fully opaque faces ({@link #OPAQUE}) occludes like stone: neighbours and the
	 * mesher hide faces against it and cave culling sees through nothing. The rest occlude nothing, like glass. The
	 * default would ask the per-position shape with no level, which is a full cube for every generated block.
	 */
	@Override
	protected VoxelShape getOcclusionShape(BlockState state) {
		return state.getValue(OPAQUE) ? Shapes.block() : Shapes.empty();
	}

	@Override
	protected SoundType getSoundType(BlockState state) {
		return com.yeyito.littlechemistry.sound.DynamicBlockSounds.soundType(state.getValue(MATERIAL).soundType());
	}

	/**
	 * Vanilla ignores {@code heldItemTransformedTo} on a block's {@code useItemOn} (only item use applies it), so a result
	 * that swaps the held stack (a single empty bucket filled from a tank) would leave the used-up stack in the hand and
	 * lose the new one. Put it in the hand here.
	 */
	static InteractionResult applyHeldTransform(Player player, InteractionHand hand, ItemStack used, InteractionResult result) {
		if (hand == null) return result;
		ItemStack replacement = handReplacement(result, player.getItemInHand(hand));
		if (replacement != null) player.setItemInHand(hand, replacement);
		return result;
	}

	/** The stack the hand must hold after a block use, or null when the hand already holds the right one. */
	static @org.jspecify.annotations.Nullable ItemStack handReplacement(InteractionResult result, ItemStack inHand) {
		if (!(result instanceof InteractionResult.Success success)) return null;
		ItemStack transformed = success.heldItemTransformedTo();
		return transformed == null || transformed == inHand ? null : transformed;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos position,
			Player player, InteractionHand hand, BlockHitResult hit) {
		DynamicBlockEntity target = canonicalEntity(level, position);
		if (target != null) {
			position = target.getBlockPos();
			state = target.getBlockState();
		}
		DynamicContentDefinition definition = definition(level, position);
		InteractionResult bucket = com.yeyito.littlechemistry.transport.TankBuckets.use(
				definition, level, position, player, hand, heldStack);
		if (bucket != null) return applyHeldTransform(player, hand, heldStack, bucket);
		// Use behavior goes first, then the native inventory: storage that waxes, scrapes, or steps a dial on use returns
		// a result, and PASS opens the inventory as usual.
		if (definition != null && DynamicBehaviorSource.supports(
				definition.behaviorSource(), DynamicBehaviorCapability.USE_PLACED_BLOCK)) {
			if (level.isClientSide()) return InteractionResult.SUCCESS;
				if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
					InteractionResult result = DynamicBehaviorRegistry.usePlacedBlock(
							definition, serverLevel, serverPlayer, hand, heldStack, position, state, hit);
					if (result != InteractionResult.PASS) return applyHeldTransform(player, hand, heldStack, result);
				}
			}
			InteractionResult screen = com.yeyito.littlechemistry.screen.ScreenServer.useBlock(level, position, player, definition);
			if (screen != null) return screen;
			if (definition != null && definition.storage() != null) return openStorage(level, position, player, definition);
			if (definition != null && definition.workstation() != null) {
				return openWorkstation(level, position, player);
			}
			return super.useItemOn(heldStack, state, level, position, player, hand, hit);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos position,
			Player player, BlockHitResult hit) {
		DynamicBlockEntity target = canonicalEntity(level, position);
		if (target != null) {
			position = target.getBlockPos();
			state = target.getBlockState();
		}
		DynamicContentDefinition definition = definition(level, position);
		if (definition != null && DynamicBehaviorSource.supports(
				definition.behaviorSource(), DynamicBehaviorCapability.USE_PLACED_BLOCK)) {
			if (level.isClientSide()) return InteractionResult.SUCCESS;
				if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer serverPlayer) {
				InteractionResult result = DynamicBehaviorRegistry.usePlacedBlock(
						definition, serverLevel, serverPlayer, null, ItemStack.EMPTY, position, state, hit);
				if (result != InteractionResult.PASS) return result;
				}
			}
			InteractionResult screen = com.yeyito.littlechemistry.screen.ScreenServer.useBlock(level, position, player, definition);
			if (screen != null) return screen;
			if (definition != null && definition.storage() != null) return openStorage(level, position, player, definition);
			if (definition != null && definition.workstation() != null) {
				return openWorkstation(level, position, player);
			}
			return super.useWithoutItem(state, level, position, player, hit);
		}

	private static InteractionResult openWorkstation(Level level, BlockPos position, Player player) {
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		if (player instanceof ServerPlayer serverPlayer
				&& level.getBlockEntity(position) instanceof DynamicBlockEntity workstation
				&& workstation.isWorkstation()) {
			serverPlayer.openMenu(workstation);
			return InteractionResult.CONSUME;
		}
		return InteractionResult.FAIL;
	}

	private static InteractionResult openStorage(Level level, BlockPos position, Player player,
			DynamicContentDefinition definition) {
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		if (player instanceof ServerPlayer serverPlayer
				&& level.getBlockEntity(position) instanceof DynamicBlockEntity storage && storage.isStorage()) {
			int rows = definition.storage().rows();
			serverPlayer.openMenu(new SimpleMenuProvider(
					(id, inventory, ignored) -> new DynamicItemStorageMenu(
							storageMenuType(rows), id, inventory, storage, rows, -1),
					DynamicContentObjects.displayName(definition)));
			return InteractionResult.CONSUME;
		}
		return InteractionResult.FAIL;
	}

	private static MenuType<ChestMenu> storageMenuType(int rows) {
		return switch (rows) {
			case 1 -> MenuType.GENERIC_9x1;
			case 2 -> MenuType.GENERIC_9x2;
			case 3 -> MenuType.GENERIC_9x3;
			case 4 -> MenuType.GENERIC_9x4;
			case 5 -> MenuType.GENERIC_9x5;
			case 6 -> MenuType.GENERIC_9x6;
			default -> throw new IllegalArgumentException("Unsupported storage row count");
		};
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos position, CollisionContext context) {
		DynamicContentDefinition definition = definition(level, position);
		if (definition != null && definition.item() != null && definition.item().placement() != null) {
			return definition.item().placement().shape() == DynamicPlacedShape.TORCH
					? Shapes.box(6.0 / 16.0, 0, 6.0 / 16.0, 10.0 / 16.0, 10.0 / 16.0, 10.0 / 16.0)
					: Shapes.box(1.0 / 16.0, 0, 1.0 / 16.0, 15.0 / 16.0, 1, 15.0 / 16.0);
		}
		if (definition == null || definition.block() == null) return Shapes.block();
		if (definition.block().assembly() != null) {
			return customShape(assemblyElements(definition, state, level, position), false,
					modelFacing(definition, state));
		}
		if (definition.connections() != null && definition.blockModel() != null) {
			return customShape(connectionElements(definition, level, position), false, modelFacing(definition, state));
		}
		return switch (definition.block().shape()) {
			case FULL_CUBE, NO_COLLISION -> Shapes.block();
			case SLAB -> Shapes.rotate(SLAB_SHAPE, modelOrientation(definition, state));
			case STAR, CROSS -> Shapes.rotate(PLANT_SHAPE, modelOrientation(definition, state));
			case TORCH -> Shapes.rotate(TORCH_SHAPE, modelOrientation(definition, state));
			case FENCE -> fenceShape(level, position, 1.0);
			case CUSTOM -> customShape(definition.blockModel(), false, modelOrientation(definition, state));
		};
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos position, CollisionContext context) {
		DynamicContentDefinition definition = definition(level, position);
		return collisionShape(definition, state, level, position);
	}

	static VoxelShape collisionShape(DynamicContentDefinition definition, BlockState state,
			BlockGetter level, BlockPos position) {
		if (definition != null && definition.item() != null && definition.item().placement() != null) return Shapes.empty();
		if (definition == null || definition.block() == null) return Shapes.block();
		if (definition.block().assembly() != null) {
			return customShape(assemblyElements(definition, state, level, position), true,
					modelFacing(definition, state));
		}
		if (definition.connections() != null && definition.blockModel() != null) {
			return customShape(connectionElements(definition, level, position), true, modelFacing(definition, state));
		}
		return switch (definition.block().shape()) {
			case FULL_CUBE -> Shapes.block();
			case SLAB -> Shapes.rotate(SLAB_SHAPE, modelOrientation(definition, state));
			case NO_COLLISION, STAR, CROSS, TORCH -> Shapes.empty();
			case FENCE -> fenceShape(level, position, 1.5);
			case CUSTOM -> customShape(definition.blockModel(), true, modelOrientation(definition, state));
		};
	}

	private static final VoxelShape SLAB_SHAPE = Shapes.box(0, 0, 0, 1, 0.5, 1);
	private static final VoxelShape PLANT_SHAPE = Shapes.box(1.0 / 16.0, 0, 1.0 / 16.0, 15.0 / 16.0, 1, 15.0 / 16.0);
	private static final VoxelShape TORCH_SHAPE = Shapes.box(7.0 / 16.0, 0, 7.0 / 16.0, 9.0 / 16.0, 10.0 / 16.0, 9.0 / 16.0);

	static VoxelShape customShape(DynamicBlockModel model, boolean collisionOnly, Direction facing) {
		return customShape(model, collisionOnly, DynamicBlockOrientation.yaw(facing));
	}

	static VoxelShape customShape(DynamicBlockModel model, boolean collisionOnly, OctahedralGroup orientation) {
		if (model == null) return collisionOnly ? Shapes.empty() : Shapes.block();
		return customShape(model.elements(), collisionOnly, orientation);
	}

	/**
	 * Built shapes by element list identity: building one costs milliseconds for a detailed model, and the game asks
	 * for the shape of the block under the crosshair several times per frame. Definitions are immutable; a replaced
	 * definition brings new lists, and the bounded map drops stale ones.
	 */
	private static final java.util.concurrent.ConcurrentHashMap<ShapeKey, VoxelShape> SHAPES =
			new java.util.concurrent.ConcurrentHashMap<>();
	private static final int MAX_CACHED_SHAPES = 4096;

	private record ShapeKey(IdentityList elements, boolean collisionOnly, OctahedralGroup orientation) {
	}

	private record IdentityList(List<DynamicBlockModelElement> list) {
		@Override public boolean equals(Object other) {
			return other instanceof IdentityList identity && identity.list == list;
		}

		@Override public int hashCode() {
			return System.identityHashCode(list);
		}
	}

	static VoxelShape customShape(List<DynamicBlockModelElement> elements, boolean collisionOnly, Direction facing) {
		return customShape(elements, collisionOnly, DynamicBlockOrientation.yaw(facing));
	}

	public static VoxelShape customShape(List<DynamicBlockModelElement> elements, boolean collisionOnly,
			OctahedralGroup orientation) {
		ShapeKey key = new ShapeKey(new IdentityList(elements), collisionOnly, orientation);
		VoxelShape cached = SHAPES.get(key);
		if (cached != null) return cached;
		VoxelShape built = buildCustomShape(elements, collisionOnly, orientation);
		if (SHAPES.size() >= MAX_CACHED_SHAPES) SHAPES.clear();
		SHAPES.put(key, built);
		return built;
	}

	private static VoxelShape buildCustomShape(List<DynamicBlockModelElement> elements, boolean collisionOnly,
			OctahedralGroup orientation) {
		VoxelShape result = Shapes.empty();
		for (DynamicBlockModelElement element : elements) {
			if (collisionOnly && !element.collision()) continue;
			result = Shapes.joinUnoptimized(result, Shapes.box(
					element.fromX() / 16.0, element.fromY() / 16.0, element.fromZ() / 16.0,
					element.toX() / 16.0, element.toY() / 16.0, element.toZ() / 16.0), BooleanOp.OR);
		}
		return Shapes.rotate(result.optimize(), orientation);
	}

	/** The core plus the connection parts of the faces this placed block joins (model space). */
	public static List<DynamicBlockModelElement> connectionElements(DynamicContentDefinition definition,
			BlockGetter level, BlockPos position) {
		int links = level.getBlockEntity(position) instanceof DynamicBlockEntity blockEntity
				? com.yeyito.littlechemistry.transport.TransportRuntime.localLinks(blockEntity, definition) : 0;
		return com.yeyito.littlechemistry.transport.ConnectionGeometry.elements(
				definition.blockModel().elements(), definition.connections(), links);
	}

	static List<DynamicBlockModelElement> assemblyElements(DynamicContentDefinition definition,
			BlockState state, BlockGetter level, BlockPos position) {
		BlockPos offset = level.getBlockEntity(position) instanceof DynamicBlockEntity blockEntity
				? blockEntity.assemblyOffset() : BlockPos.ZERO;
		return DynamicBlockAssemblyRuntime.selectedElements(definition, offset, state);
	}

	/**
	 * The yaw of a placed block: its {@code facing} when its model turns with it (directional blocks, assemblies,
	 * placement rotations), else north. Assemblies lay out their cells with it.
	 */
	public static Direction modelFacing(DynamicContentDefinition definition, BlockState state) {
		return definition.block().rotation() != DynamicBlockRotation.NONE ? state.getValue(FACING) : Direction.NORTH;
	}

	/** The full model rotation of a placed block, tilts included; see {@link DynamicBlockOrientation}. */
	public static OctahedralGroup modelOrientation(DynamicContentDefinition definition, BlockState state) {
		return DynamicBlockOrientation.of(definition, state);
	}

	/** Maps a model-local direction to the world direction when its north face points toward {@code facing}. */
	public static Direction orientFromNorth(Direction direction, Direction facing) {
		if (direction.getAxis().isVertical()) return direction;
		return switch (facing) {
			case EAST -> direction.getClockWise();
			case SOUTH -> direction.getOpposite();
			case WEST -> direction.getCounterClockWise();
			default -> direction;
		};
	}

	public static boolean connectsFence(BlockGetter level, BlockPos position, Direction direction) {
		if (direction.getAxis().isVertical()) return false;
		BlockPos neighborPosition = position.relative(direction);
		DynamicContentDefinition neighborDefinition = definition(level, neighborPosition);
		if (neighborDefinition != null && neighborDefinition.block() != null
				&& neighborDefinition.block().shape() == DynamicBlockShape.FENCE) {
			return true;
		}
		BlockState neighbor = level.getBlockState(neighborPosition);
		if (neighbor.is(BlockTags.FENCES)) return true;
		if (neighbor.getBlock() instanceof FenceGateBlock) {
			return FenceGateBlock.connectsToDirection(neighbor, direction.getOpposite());
		}
		return neighbor.isFaceSturdy(level, neighborPosition, direction.getOpposite());
	}

	static VoxelShape fenceShape(BlockGetter level, BlockPos position, double height) {
		VoxelShape shape = Shapes.box(6.0 / 16.0, 0, 6.0 / 16.0, 10.0 / 16.0, height, 10.0 / 16.0);
		if (connectsFence(level, position, Direction.NORTH)) {
			shape = Shapes.or(shape, Shapes.box(7.0 / 16.0, 0, 0, 9.0 / 16.0, height, 8.0 / 16.0));
		}
		if (connectsFence(level, position, Direction.SOUTH)) {
			shape = Shapes.or(shape, Shapes.box(7.0 / 16.0, 0, 8.0 / 16.0, 9.0 / 16.0, height, 1));
		}
		if (connectsFence(level, position, Direction.WEST)) {
			shape = Shapes.or(shape, Shapes.box(0, 0, 7.0 / 16.0, 8.0 / 16.0, height, 9.0 / 16.0));
		}
		if (connectsFence(level, position, Direction.EAST)) {
			shape = Shapes.or(shape, Shapes.box(8.0 / 16.0, 0, 7.0 / 16.0, 1, height, 9.0 / 16.0));
		}
		return shape;
	}

	@Override
	protected boolean isSignalSource(BlockState state) {
		return true;
	}

	/** Dust bends toward generated blocks that emit redstone, not toward every generated block. */
	@Override
	protected boolean shouldRedstoneWireConnectTo(BlockState state, BlockGetter level, BlockPos position,
			Direction direction) {
		if (direction == null || !(level.getBlockEntity(position) instanceof DynamicBlockEntity entity)) return false;
		if (entity.hasRuntimeRedstone()) return true;
		DynamicContentDefinition definition = DynamicContentCatalog.find(entity.contentId());
		return definition != null && definition.block() != null
				&& (definition.block().redstonePower() > 0 || DynamicRedstone.emitsAtRuntime(definition));
	}

	/**
	 * Weak power toward the asking neighbour: the definition's constant {@code redstonePower} (like a redstone block)
	 * or whatever the block's behavior set at runtime for that side.
	 */
	@Override
	protected int getSignal(BlockState state, BlockGetter level, BlockPos position, Direction direction) {
		if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity entity)) return 0;
		DynamicContentDefinition definition = DynamicContentCatalog.find(entity.contentId());
		if (definition == null || definition.block() == null) return 0;
		Direction toward = direction.getOpposite();
		return Math.max(definition.block().redstonePower(),
				Math.max(entity.redstoneOutput(toward, false), entity.redstoneOutput(toward, true)));
	}

	/** Strong power, set only at runtime: it also powers through the block it reaches, like a lever's. */
	@Override
	protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos position, Direction direction) {
		return level.getBlockEntity(position) instanceof DynamicBlockEntity entity
				? entity.redstoneOutput(direction.getOpposite(), true) : 0;
	}

	@Override
	protected boolean hasAnalogOutputSignal(BlockState state) {
		return true;
	}

	/**
	 * A runtime reading set by behavior wins, then the definition's constant {@code comparatorPower}; storage and
	 * workstations otherwise read their inventory's fullness like a chest or furnace.
	 */
	@Override
	protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos position, Direction direction) {
		DynamicBlockEntity entity = canonicalEntity(level, position);
		if (entity == null) return 0;
		DynamicContentDefinition definition = DynamicContentCatalog.find(entity.contentId());
		if (definition == null || definition.block() == null) return 0;
		if (entity.comparatorOutput() >= 0) return entity.comparatorOutput();
		if (definition.block().comparatorPower() > 0) return definition.block().comparatorPower();
		return entity.inventoryComparatorOutput();
	}

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos position) {
		DynamicBlockEntity target = canonicalEntity(level, position);
		if (target != null) position = target.getBlockPos();
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity workstation
				&& workstation.isWorkstationLocked()) return 0.0F;
		DynamicContentDefinition definition = definition(level, position);
		if (definition != null && definition.item() != null && definition.item().placement() != null) return 1.0F;
		if (definition == null || definition.block() == null) {
			return super.getDestroyProgress(state, player, level, position);
		}
		DynamicBlockProperties properties = definition.block();
		boolean correctTool = DynamicBlockMining.correctTool(properties, player.getMainHandItem());
		// Like vanilla, a tool of the right kind digs at its own speed even below the mining tier (it just drops nothing).
		float speed = properties.preferredTool().matches(player.getMainHandItem()) ? player.getDestroySpeed(state) : 1.0F;
		int divisor = !properties.requiresCorrectTool() || correctTool ? 30 : 100;
		return speed / properties.hardness() / divisor;
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos position, BlockState state, Player player) {
		if (player.preventsBlockDrops() && level instanceof net.minecraft.server.level.ServerLevel server) {
			KeptBlockContents.creativeBreak(server, position);
		}
		if (!DynamicBlockAssemblyRuntime.removing()
				&& level.getBlockEntity(position) instanceof DynamicBlockEntity member) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(member.contentId());
			if (definition != null && definition.block() != null && definition.block().assembly() != null) {
				DynamicBlockEntity root = DynamicBlockAssemblyRuntime.rootEntity(level, position);
				if (root != null) {
					DynamicBlockAssemblyRuntime.beginRemoval();
					try {
						DynamicBlockAssemblyRuntime.removeOtherMembers(level, root, root.getBlockPos());
						if (member != root) level.destroyBlock(root.getBlockPos(), true, player);
					} finally {
						DynamicBlockAssemblyRuntime.endRemoval();
					}
				}
			}
		}
		return super.playerWillDestroy(level, position, state, player);
	}

	@Override
	public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos position, BlockState state,
			BlockEntity blockEntity, ItemStack destroyedWith) {
		if (blockEntity instanceof DynamicBlockEntity member
				&& !member.assemblyOffset().equals(BlockPos.ZERO)) return;
		DynamicContentDefinition definition = blockEntity instanceof DynamicBlockEntity dynamic
				? DynamicContentCatalog.find(dynamic.contentId()) : null;
		if (definition == null || definition.block() == null || !definition.block().requiresCorrectTool()
				|| DynamicBlockMining.correctTool(definition.block(), destroyedWith)) {
			super.playerDestroy(level, player, position, state, blockEntity, destroyedWith);
		} else {
			player.awardStat(Stats.BLOCK_MINED.get(this));
			player.causeFoodExhaustion(0.005F);
		}
		if (definition != null) {
			DynamicBehaviorRegistry.brokenBlock(definition, level, player, position, state, destroyedWith);
		}
	}

	@Override
	protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos position,
			boolean movedByPiston) {
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity dynamic) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(dynamic.contentId());
			if (dynamic.assemblyOffset().equals(BlockPos.ZERO) && !dynamic.isEmpty()) {
				net.minecraft.world.Containers.dropContents(level, position, dynamic.drainWorkstationItems());
			}
		}
		super.affectNeighborsAfterRemoval(state, level, position, movedByPiston);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos position, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, position, state, placer, stack);
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null && level instanceof ServerLevel serverLevel) {
			DynamicBehaviorRegistry.placedBlock(definition, serverLevel, placer, position, state, stack);
		}
	}

	@Override
	protected void attack(BlockState state, Level level, BlockPos position, Player player) {
		super.attack(state, level, position, player);
		DynamicBlockEntity target = canonicalEntity(level, position);
		if (target != null) {
			position = target.getBlockPos();
			state = target.getBlockState();
		}
		DynamicContentDefinition definition = definition(level, position);
		if (definition != null && level instanceof ServerLevel serverLevel
				&& player instanceof ServerPlayer serverPlayer) {
			DynamicBehaviorRegistry.attackPlacedBlock(definition, serverLevel, serverPlayer, position, state);
		}
	}

	@Override
	public void stepOn(Level level, BlockPos position, BlockState state, Entity entity) {
		super.stepOn(level, position, state, entity);
		DynamicBlockEntity target = canonicalEntity(level, position);
		if (target != null) {
			position = target.getBlockPos();
			state = target.getBlockState();
		}
		DynamicContentDefinition definition = definition(level, position);
		if (com.yeyito.littlechemistry.transport.ConveyorBelts.isBelt(definition)) {
			com.yeyito.littlechemistry.transport.ConveyorBelts.carry(level, position, state, entity, definition);
		}
		if (definition != null && level instanceof ServerLevel serverLevel) {
			DynamicBehaviorRegistry.stepOnBlock(definition, serverLevel, position, state, entity);
		}
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos position, Entity entity, double fallDistance) {
		super.fallOn(level, state, position, entity, fallDistance);
		DynamicBlockEntity target = canonicalEntity(level, position);
		if (target != null) {
			position = target.getBlockPos();
			state = target.getBlockState();
		}
		DynamicContentDefinition definition = definition(level, position);
		if (definition != null && level instanceof ServerLevel serverLevel) {
			DynamicBehaviorRegistry.fallOnBlock(definition, serverLevel, position, state, entity, fallDistance);
		}
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos position, Entity entity,
			InsideBlockEffectApplier effects, boolean isEntry) {
		super.entityInside(state, level, position, entity, effects, isEntry);
		DynamicBlockEntity target = canonicalEntity(level, position);
		if (target != null) {
			position = target.getBlockPos();
			state = target.getBlockState();
		}
		DynamicContentDefinition definition = definition(level, position);
		if (definition != null && level instanceof ServerLevel serverLevel) {
			DynamicBehaviorRegistry.entityInsideBlock(
					definition, serverLevel, position, state, entity, effects, isEntry);
		}
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos position, RandomSource random) {
		super.randomTick(state, level, position, random);
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity member
				&& !member.assemblyOffset().equals(BlockPos.ZERO)) return;
		DynamicContentDefinition definition = definition(level, position);
		if (definition != null) {
			DynamicBehaviorRegistry.randomTickBlock(definition, level, position, state, random);
		}
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos position, RandomSource random) {
		super.tick(state, level, position, random);
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity member
				&& !member.assemblyOffset().equals(BlockPos.ZERO)) return;
		DynamicContentDefinition definition = definition(level, position);
		if (definition != null) {
			DynamicBehaviorRegistry.scheduledTickBlock(definition, level, position, state, random);
		}
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos position, Block neighbor,
			Orientation orientation, boolean movedByPiston) {
		super.neighborChanged(state, level, position, neighbor, orientation, movedByPiston);
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity member
				&& !member.assemblyOffset().equals(BlockPos.ZERO)) return;
		DynamicContentDefinition definition = definition(level, position);
		if (definition != null && level instanceof ServerLevel serverLevel) {
			DynamicBehaviorRegistry.neighborChangedBlock(
					definition, serverLevel, position, state, neighbor, orientation, movedByPiston);
		}
	}

	@Override
	protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
		super.onProjectileHit(level, state, hit, projectile);
		BlockPos position = hit.getBlockPos();
		DynamicBlockEntity target = canonicalEntity(level, position);
		if (target != null) {
			position = target.getBlockPos();
			state = target.getBlockState();
		}
		DynamicContentDefinition definition = definition(level, position);
		if (definition != null && level instanceof ServerLevel serverLevel) {
			DynamicBehaviorRegistry.projectileHitBlock(
					definition, serverLevel, position, state, hit, projectile);
		}
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos position, RandomSource random) {
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity member
				&& !member.assemblyOffset().equals(BlockPos.ZERO)) return;
		DynamicContentDefinition definition = definition(level, position);
		if (definition == null || definition.block() == null) {
			return;
		}
		for (DynamicParticleEmitter emitter : definition.block().particles()) {
			if (random.nextDouble() >= emitter.chancePerTick()) {
				continue;
			}
			for (int index = 0; index < emitter.count(); index++) {
				double x = position.getX() + random.nextDouble();
				double y = position.getY() + (emitter.topSurface() ? 1.02 : random.nextDouble());
				double z = position.getZ() + random.nextDouble();
				double velocity = emitter.velocity();
				double velocityX = (random.nextDouble() - 0.5) * velocity;
				double velocityZ = (random.nextDouble() - 0.5) * velocity;
				if (emitter.custom()) {
					level.addParticle(DynamicParticleOptions.of(definition, emitter.customParticleId()),
							x, y, z, velocityX, velocity, velocityZ);
				} else {
					ParticleOptions particle = emitter.vanillaParticle();
					level.addParticle(particle, x, y, z, velocityX, velocity, velocityZ);
				}
			}
		}
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos position, BlockState state, boolean includeData) {
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity blockEntity) {
			DynamicContentDefinition definition = DynamicContentCatalog.find(blockEntity.contentId());
			if (definition != null) return DynamicContentObjects.createStack(definition);
		}
		return new ItemStack(DynamicContentObjects.BLOCK_ITEM);
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		BlockEntity blockEntity = params.getOptionalParameter(LootContextParams.BLOCK_ENTITY);
		DynamicBlockEntity dynamic = blockEntity instanceof DynamicBlockEntity entity ? entity : null;
		DynamicContentDefinition definition = dynamic != null ? DynamicContentCatalog.find(dynamic.contentId()) : null;
		List<ItemStack> drops;
		if (definition != null && definition.item() != null && definition.item().placement() != null) {
			drops = List.of(DynamicContentObjects.createStack(definition));
		} else if (definition != null && definition.block() != null) {
			drops = DynamicBlockDropEvaluator.evaluate(definition, params);
		} else {
			return super.getDrops(state, params);
		}
		drops = new java.util.ArrayList<>(drops);
		KeptBlockContents.claim(dynamic, drops, definition);
		if (DynamicBehaviorRegistry.supports(definition, com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability.BLOCK_DROPS)) {
			net.minecraft.world.phys.Vec3 origin = params.getOptionalParameter(LootContextParams.ORIGIN);
			BlockPos position = origin == null ? dynamic.getBlockPos() : BlockPos.containing(origin);
			ItemStack tool = params.getOptionalParameter(LootContextParams.TOOL) instanceof ItemStack held ? held : ItemStack.EMPTY;
			DynamicBehaviorRegistry.blockDrops(definition, new com.yeyito.littlechemistry.behavior.DynamicBlockDrops(
					params.getLevel(), position, state, dynamic, params.getOptionalParameter(LootContextParams.THIS_ENTITY),
					tool,
					params.getOptionalParameter(LootContextParams.EXPLOSION_RADIUS) != null,
					dynamic.generatedStateSnapshot(), drops, definition));
			drops.removeIf(stack -> stack == null || stack.isEmpty());
		}
		return drops;
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos position) {
		DynamicContentDefinition definition = definition(level, position);
		DynamicPlacementProperties placement = definition == null || definition.item() == null
				? null : definition.item().placement();
		if (placement == null) return DynamicBlockPlacementRules.canSurvive(definition, state, level, position);
		BlockPos below = position.below();
		BlockState support = level.getBlockState(below);
		return placement.canPlaceOn(support, level, below);
	}

	/** Placement rules may let other placements replace the block, like grass. */
	@Override
	protected boolean canBeReplaced(BlockState state, net.minecraft.world.item.context.BlockPlaceContext context) {
		return DynamicBlockPlacementRules.replaceable(context);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks,
			BlockPos position, Direction directionToNeighbour, BlockPos neighbourPosition,
			BlockState neighbourState, RandomSource random) {
		if (state.getValue(WATERLOGGED)) {
			ticks.scheduleTick(position, Fluids.WATER, Fluids.WATER.getTickDelay(level));
		}
		if (DynamicBlockPlacementRules.supportChanged(state, level, position, directionToNeighbour)
				&& !canSurvive(state, level, position)) {
			return Blocks.AIR.defaultBlockState();
		}
		if (level instanceof Level world && !world.isClientSide()
				&& level.getBlockEntity(position) instanceof DynamicBlockEntity generated) {
			com.yeyito.littlechemistry.transport.TransportRuntime.neighborChanged(world, position, generated,
					directionToNeighbour, neighbourPosition, neighbourState);
		}
		return super.updateShape(state, level, ticks, position, directionToNeighbour, neighbourPosition, neighbourState, random);
	}

	static DynamicContentDefinition definition(BlockGetter level, BlockPos position) {
		if (level.getBlockEntity(position) instanceof DynamicBlockEntity blockEntity
				&& blockEntity.contentId() != null) {
			return DynamicContentCatalog.find(blockEntity.contentId());
		}
		return null;
	}

	private static DynamicBlockEntity canonicalEntity(BlockGetter level, BlockPos position) {
		DynamicBlockEntity root = DynamicBlockAssemblyRuntime.rootEntity(level, position);
		return root != null ? root : level.getBlockEntity(position) instanceof DynamicBlockEntity entity ? entity : null;
	}

}
