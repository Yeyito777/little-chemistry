package com.yeyito.littlechemistry.plain;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.content.DynamicBlockMining;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicPlainState;
import com.yeyito.littlechemistry.content.DynamicWorldgenAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One pooled plain carrier ({@code little_chemistry:plain_<n>}): a block with no block entity whose look and rules
 * come from the definition bound to its slot ({@link PlainBlocks}). {@link #VARIANT} is the index of the definition's
 * named state, {@link #FACING} its horizontal facing. Light, occlusion, and random ticking are cached on the block
 * states by vanilla; {@link PlainBlocks} rewrites those caches whenever the slot's binding changes.
 */
public final class PlainCarrierBlock extends Block {
	public static final IntegerProperty VARIANT = IntegerProperty.create("variant", 0,
			com.yeyito.littlechemistry.content.DynamicPlainBlock.MAX_STATES - 1);
	public static final EnumProperty<Direction> FACING = BlockStateProperties.HORIZONTAL_FACING;
	private final int slot;

	public PlainCarrierBlock(int slot, Properties properties) {
		super(properties);
		this.slot = slot;
		registerDefaultState(stateDefinition.any().setValue(VARIANT, 0).setValue(FACING, Direction.NORTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(VARIANT, FACING);
	}

	public int slot() {
		return slot;
	}

	public @Nullable DynamicContentDefinition definition() {
		return PlainBlocks.bound(slot);
	}

	private @Nullable DynamicPlainState plainState(BlockState state) {
		return PlainBlocks.plainState(definition(), state);
	}

	// ---- cached per state (rewritten on binding)

	@Override
	protected VoxelShape getOcclusionShape(BlockState state) {
		return PlainLooks.opaque(definition(), state) ? Shapes.block() : Shapes.empty();
	}

	@Override
	protected int getLightDampening(BlockState state) {
		return PlainLooks.opaque(definition(), state) ? 15 : 0;
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return !PlainLooks.opaque(definition(), state);
	}

	@Override
	protected boolean isRandomlyTicking(BlockState state) {
		DynamicContentDefinition definition = definition();
		return definition != null && PlainBlocks.supports(definition, DynamicBehaviorCapability.RANDOM_TICK_BLOCK);
	}

	// ---- shape

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos position, CollisionContext context) {
		return PlainLooks.shape(definition(), state, level, position, false);
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos position, CollisionContext context) {
		return PlainLooks.shape(definition(), state, level, position, true);
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.rotate(mirror.getRotation(state.getValue(FACING)));
	}

	// ---- redstone: the definition's constant power, like a redstone block

	@Override
	protected boolean isSignalSource(BlockState state) {
		DynamicContentDefinition definition = definition();
		return definition != null && definition.block() != null && definition.block().redstonePower() > 0;
	}

	@Override
	protected int getSignal(BlockState state, BlockGetter level, BlockPos position, Direction direction) {
		DynamicContentDefinition definition = definition();
		return definition == null || definition.block() == null ? 0 : definition.block().redstonePower();
	}

	// ---- mining, sound, drops

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos position) {
		DynamicContentDefinition definition = definition();
		DynamicPlainState plain = plainState(state);
		if (definition == null || definition.block() == null || plain == null) return 1.0F;
		DynamicBlockProperties properties = definition.block();
		float hardness = plain.hardnessFor(properties);
		if (hardness < 0) return 0.0F;
		if (hardness == 0) return 1.0F;
		boolean rightKind = properties.preferredTool().matches(player.getMainHandItem());
		boolean correctTool = DynamicBlockMining.correctTool(properties, player.getMainHandItem());
		float speed = rightKind ? player.getDestroySpeed(toolProxy(properties, state)) : 1.0F;
		int divisor = !properties.requiresCorrectTool() || correctTool ? 30 : 100;
		return speed / hardness / divisor;
	}

	private static BlockState toolProxy(DynamicBlockProperties properties, BlockState fallback) {
		return switch (properties.preferredTool()) {
			case PICKAXE -> Blocks.STONE.defaultBlockState();
			case AXE -> Blocks.OAK_PLANKS.defaultBlockState();
			case SHOVEL -> Blocks.DIRT.defaultBlockState();
			case HOE -> Blocks.HAY_BLOCK.defaultBlockState();
			case SWORD -> Blocks.COBWEB.defaultBlockState();
			case NONE -> fallback;
		};
	}

	@Override
	public float getExplosionResistance() {
		DynamicContentDefinition definition = definition();
		return definition == null || definition.block() == null ? super.getExplosionResistance()
				: definition.block().effectiveBlastResistance();
	}

	@Override
	protected SoundType getSoundType(BlockState state) {
		DynamicContentDefinition definition = definition();
		DynamicPlainState plain = plainState(state);
		if (definition == null || definition.block() == null || plain == null) return super.getSoundType(state);
		return com.yeyito.littlechemistry.sound.DynamicBlockSounds.soundType(plain.materialFor(definition.block()).soundType());
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		DynamicContentDefinition definition = definition();
		return definition == null ? List.of() : DynamicWorldgenAccess.drops(definition, params);
	}

	@Override
	public void playerDestroy(ServerLevel level, ServerPlayer player, BlockPos position, BlockState state,
			@Nullable BlockEntity blockEntity, ItemStack destroyedWith) {
		DynamicContentDefinition definition = definition();
		if (definition == null || definition.block() == null || !definition.block().requiresCorrectTool()
				|| DynamicBlockMining.correctTool(definition.block(), destroyedWith)) {
			super.playerDestroy(level, player, position, state, blockEntity, destroyedWith);
		} else {
			player.awardStat(Stats.BLOCK_MINED.get(this));
			player.causeFoodExhaustion(0.005F);
		}
		if (definition != null) DynamicBehaviorRegistry.brokenBlock(definition, level, player, position, state, destroyedWith);
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos position, BlockState state, boolean includeData) {
		DynamicContentDefinition definition = definition();
		return definition == null ? ItemStack.EMPTY : DynamicContentObjects.createStack(definition);
	}

	// ---- behaviors (those that need no block entity)

	@Override
	public void setPlacedBy(Level level, BlockPos position, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, position, state, placer, stack);
		DynamicContentDefinition definition = definition();
		if (definition != null && level instanceof ServerLevel server) {
			DynamicBehaviorRegistry.placedBlock(definition, server, placer, position, state, stack);
		}
	}

	@Override
	protected InteractionResult useItemOn(ItemStack heldStack, BlockState state, Level level, BlockPos position,
			Player player, InteractionHand hand, BlockHitResult hit) {
		return use(state, level, position, player, hand, heldStack, hit);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos position, Player player,
			BlockHitResult hit) {
		return use(state, level, position, player, null, ItemStack.EMPTY, hit);
	}

	private InteractionResult use(BlockState state, Level level, BlockPos position, Player player,
			@Nullable InteractionHand hand, ItemStack held, BlockHitResult hit) {
		DynamicContentDefinition definition = definition();
		if (definition == null || !DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.USE_PLACED_BLOCK)) {
			return hand == null ? InteractionResult.PASS : InteractionResult.TRY_WITH_EMPTY_HAND;
		}
		if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer serverPlayer)) {
			return InteractionResult.SUCCESS;
		}
		return DynamicBehaviorRegistry.usePlacedBlock(definition, server, serverPlayer, hand, held, position, state, hit);
	}

	@Override
	protected void attack(BlockState state, Level level, BlockPos position, Player player) {
		super.attack(state, level, position, player);
		DynamicContentDefinition definition = definition();
		if (definition != null && level instanceof ServerLevel server && player instanceof ServerPlayer serverPlayer) {
			DynamicBehaviorRegistry.attackPlacedBlock(definition, server, serverPlayer, position, state);
		}
	}

	@Override
	public void stepOn(Level level, BlockPos position, BlockState state, Entity entity) {
		super.stepOn(level, position, state, entity);
		DynamicContentDefinition definition = definition();
		if (definition != null && level instanceof ServerLevel server
				&& DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.STEP_ON_BLOCK)) {
			DynamicBehaviorRegistry.stepOnBlock(definition, server, position, state, entity);
		}
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos position, Entity entity, double fallDistance) {
		super.fallOn(level, state, position, entity, fallDistance);
		DynamicContentDefinition definition = definition();
		if (definition != null && level instanceof ServerLevel server
				&& DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.FALL_ON_BLOCK)) {
			DynamicBehaviorRegistry.fallOnBlock(definition, server, position, state, entity, fallDistance);
		}
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos position, Entity entity,
			InsideBlockEffectApplier effects, boolean isPrecise) {
		DynamicContentDefinition definition = definition();
		if (definition != null && level instanceof ServerLevel server
				&& DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.ENTITY_INSIDE_BLOCK)) {
			DynamicBehaviorRegistry.entityInsideBlock(definition, server, position, state, entity, effects, isPrecise);
		}
	}

	@Override
	protected void randomTick(BlockState state, ServerLevel level, BlockPos position, RandomSource random) {
		DynamicContentDefinition definition = definition();
		if (definition != null) DynamicBehaviorRegistry.randomTickBlock(definition, level, position, state, random);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos position, RandomSource random) {
		DynamicContentDefinition definition = definition();
		if (definition != null) DynamicBehaviorRegistry.scheduledTickBlock(definition, level, position, state, random);
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos position, Block neighbor,
			@Nullable Orientation orientation, boolean movedByPiston) {
		super.neighborChanged(state, level, position, neighbor, orientation, movedByPiston);
		DynamicContentDefinition definition = definition();
		if (definition != null && level instanceof ServerLevel server
				&& DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.NEIGHBOR_CHANGED_BLOCK)) {
			DynamicBehaviorRegistry.neighborChangedBlock(definition, server, position, state, neighbor, orientation,
					movedByPiston);
		}
	}

	@Override
	protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
		DynamicContentDefinition definition = definition();
		if (definition != null && level instanceof ServerLevel server
				&& DynamicBehaviorRegistry.supports(definition, DynamicBehaviorCapability.PROJECTILE_HIT_BLOCK)) {
			DynamicBehaviorRegistry.projectileHitBlock(definition, server, hit.getBlockPos(), state, hit, projectile);
		}
	}
}
