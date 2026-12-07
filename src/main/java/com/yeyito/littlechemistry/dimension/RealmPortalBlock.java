package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.Map;

/**
 * The one portal block of every realm: its {@link #SLOT} names the realm carrier it leads to, and the client tints it
 * with that realm's portal colour (the texture is a grey swirl). Entering it works like a nether portal; inside the
 * realm it leads home. It collapses when its frame is broken, and is removed when its realm is deleted.
 */
public final class RealmPortalBlock extends Block implements Portal {
	public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
	/** Low 5 bits of the carrier slot the portal leads to (the property name predates larger pools). */
	public static final IntegerProperty SLOT = IntegerProperty.create("realm", 0, 31);
	/** High bits of the carrier slot (slot = HIGH * 32 + SLOT); two small properties keep the state table small. */
	public static final IntegerProperty HIGH = IntegerProperty.create("realm_high", 0, DynamicDimensionSpec.SLOTS / 32 - 1);
	private static final Map<Direction.Axis, VoxelShape> SHAPES = Shapes.rotateHorizontalAxis(Block.column(4.0, 16.0, 0.0, 16.0));
	private static RealmPortalBlock instance;

	public RealmPortalBlock(BlockBehaviour.Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(AXIS, Direction.Axis.X).setValue(SLOT, 0).setValue(HIGH, 0));
	}

	static void register() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, LittleChemistry.id("realm_portal"));
		instance = Registry.register(BuiltInRegistries.BLOCK, key, new RealmPortalBlock(BlockBehaviour.Properties.of()
				.setId(key).noCollision().strength(-1.0F).sound(SoundType.GLASS).lightLevel(state -> 11)
				.pushReaction(PushReaction.IMMOVEABLE).noLootTable()));
	}

	public static RealmPortalBlock block() {
		return instance;
	}

	public static BlockState state(int slot, Direction.Axis axis) {
		return instance.defaultBlockState().setValue(SLOT, slot & 31).setValue(HIGH, slot >> 5).setValue(AXIS, axis);
	}

	/** The carrier slot a portal state leads to. */
	public static int slotOf(BlockState state) {
		return state.getValue(HIGH) * 32 + state.getValue(SLOT);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(AXIS, SLOT, HIGH);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPES.get(state.getValue(AXIS));
	}

	/** Collapses (like a nether portal) when a neighbour in its plane is no longer portal or solid frame. */
	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos,
			Direction direction, BlockPos neighbourPos, BlockState neighbour, RandomSource random) {
		Direction.Axis axis = state.getValue(AXIS);
		boolean inPlane = direction.getAxis() == axis || direction.getAxis() == Direction.Axis.Y;
		if (inPlane && !(neighbour.is(this) && slotOf(neighbour) == slotOf(state))
				&& (neighbour.isAir() || neighbour.canBeReplaced() || !neighbour.getFluidState().isEmpty())) {
			return Blocks.AIR.defaultBlockState();
		}
		return super.updateShape(state, level, ticks, pos, direction, neighbourPos, neighbour, random);
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects,
			boolean precise) {
		if (entity.canUsePortal(false)) entity.setAsInsidePortal(this, pos);
	}

	@Override
	public int getPortalTransitionTime(ServerLevel level, Entity entity) {
		if (!(entity instanceof Player player)) return 0;
		if (player.getAbilities().invulnerable) return 1;
		DynamicContentDefinition realm = DynamicDimensions.bySlot(level.getBlockState(entity.blockPosition()).is(this)
				? slotOf(level.getBlockState(entity.blockPosition())) : -1);
		DynamicRealmPortal portal = realm == null ? null : realm.dimension().portal();
		return portal == null ? 80 : portal.delayTicks();
	}

	@Override
	public @Nullable TeleportTransition getPortalDestination(ServerLevel current, Entity entity, BlockPos pos) {
		BlockState state = current.getBlockState(pos);
		if (!state.is(this)) return null;
		return RealmPortals.destination(current, entity, pos, slotOf(state), state.getValue(AXIS));
	}

	@Override
	public Portal.Transition getLocalTransition() {
		return Portal.Transition.NONE;
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		DynamicContentDefinition realm = DynamicDimensions.bySlot(slotOf(state));
		DynamicRealmPortal portal = realm == null ? null : realm.dimension().portal();
		if (portal == null) return;
		SoundEvent sound = sound(portal.sound());
		if (sound != null && random.nextInt(140) == 0) {
			level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, sound, SoundSource.BLOCKS, 0.35F,
					random.nextFloat() * 0.4F + 0.8F, false);
		}
		ParticleOptions particle = particle(portal.particle());
		if (particle == null) return;
		boolean alongX = state.getValue(AXIS) == Direction.Axis.X;
		for (int index = 0; index < 3; index++) {
			int flip = random.nextInt(2) * 2 - 1;
			double x = pos.getX() + (alongX ? random.nextDouble() : 0.5 + 0.25 * flip);
			double y = pos.getY() + random.nextDouble();
			double z = pos.getZ() + (alongX ? 0.5 + 0.25 * flip : random.nextDouble());
			double xa = alongX ? (random.nextFloat() - 0.5) * 0.5 : random.nextFloat() * 2.0F * flip;
			double za = alongX ? random.nextFloat() * 2.0F * flip : (random.nextFloat() - 0.5) * 0.5;
			level.addParticle(particle, x, y, z, xa, (random.nextFloat() - 0.5) * 0.5, za);
		}
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean includeData) {
		return ItemStack.EMPTY;
	}

	static @Nullable ParticleOptions particle(@Nullable String id) {
		if (id == null) return null;
		Identifier parsed = Identifier.tryParse(id);
		var type = parsed == null ? null : BuiltInRegistries.PARTICLE_TYPE.getValue(parsed);
		return type instanceof SimpleParticleType simple ? simple : null;
	}

	static @Nullable SoundEvent sound(@Nullable String id) {
		if (id == null) return null;
		Identifier parsed = Identifier.tryParse(id);
		if (parsed == null) return null;
		SoundEvent registered = BuiltInRegistries.SOUND_EVENT.getValue(parsed);
		return registered != null ? registered : SoundEvent.createVariableRangeEvent(parsed);
	}
}
