package com.yeyito.littlechemistry.fluid;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.behavior.DynamicFluidContext;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicFluidContact;
import com.yeyito.littlechemistry.content.DynamicFluidSound;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.content.DynamicFluidTemperature;
import com.yeyito.littlechemistry.content.DynamicParticleType;
import com.yeyito.littlechemistry.mixin.FlowingFluidInvoker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/**
 * A carrier fluid whose behavior comes from the generated definition bound to its slot. With no definition bound (the
 * fluid was deleted, or a client has not received the catalog yet) it neither spreads nor renders, and removes itself
 * on the server.
 */
public abstract class DynamicFluid extends FlowingFluid {
	private final int slot;

	protected DynamicFluid(int slot) {
		this.slot = slot;
	}

	public int slot() {
		return slot;
	}

	public @Nullable DynamicFluidSpec spec() {
		return DynamicFluids.spec(slot);
	}

	public @Nullable DynamicContentDefinition definition() {
		return DynamicFluids.definition(slot);
	}

	@Override
	public Fluid getFlowing() {
		return DynamicFluids.flowing(slot);
	}

	@Override
	public Fluid getSource() {
		return DynamicFluids.source(slot);
	}

	@Override
	public Item getBucket() {
		return Items.BUCKET; // The liquid block hands out the generated bucket stack itself.
	}

	@Override
	public boolean isSame(Fluid other) {
		return other instanceof DynamicFluid dynamic && dynamic.slot == slot;
	}

	@Override
	protected boolean canConvertToSource(ServerLevel level) {
		DynamicFluidSpec spec = spec();
		return spec != null && spec.infinite();
	}

	@Override
	protected void beforeDestroyingBlock(LevelAccessor level, BlockPos pos, BlockState state) {
		DynamicFluidSpec spec = spec();
		if (spec != null && spec.temperature() == DynamicFluidTemperature.HOT) {
			level.levelEvent(1501, pos, 0);
		} else {
			BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
			Block.dropResources(state, level, pos, blockEntity);
		}
	}

	@Override
	protected int getSlopeFindDistance(LevelReader level) {
		DynamicFluidSpec spec = spec();
		return spec == null ? 1 : spec.slopeFindDistance();
	}

	@Override
	protected int getDropOff(LevelReader level) {
		DynamicFluidSpec spec = spec();
		return spec == null ? 4 : spec.dropOff();
	}

	@Override
	public int getTickDelay(LevelReader level) {
		DynamicFluidSpec spec = spec();
		return spec == null ? 5 : spec.tickDelay();
	}

	@Override
	public BlockState createLegacyBlock(FluidState fluidState) {
		return DynamicFluids.block(slot).defaultBlockState().setValue(LiquidBlock.LEVEL, getLegacyLevel(fluidState));
	}

	/** A heavier fluid falling onto this one displaces it, like lava onto water. */
	@Override
	public boolean canBeReplacedWith(FluidState state, BlockGetter level, BlockPos pos, Fluid other, Direction direction) {
		return direction == Direction.DOWN && !isSame(other) && DynamicFluids.density(other) > DynamicFluids.density(this);
	}

	@Override
	protected float getExplosionResistance() {
		return 100.0F;
	}

	@Override
	public Optional<SoundEvent> getPickupSound() {
		SoundEvent custom = com.yeyito.littlechemistry.sound.DynamicSoundEvents.roleEvent(definition(),
				com.yeyito.littlechemistry.sound.DynamicSoundRole.FLUID_FILL);
		if (custom != null) return Optional.of(custom);
		DynamicFluidSpec spec = spec();
		return Optional.of(spec != null && spec.sound() == DynamicFluidSound.LAVA
				? SoundEvents.BUCKET_FILL_LAVA : SoundEvents.BUCKET_FILL);
	}

	@Override
	protected boolean isRandomlyTicking() {
		return true;
	}

	@Override
	public void tick(ServerLevel level, BlockPos pos, BlockState blockState, FluidState fluidState) {
		if (spec() == null) {
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			return;
		}
		super.tick(level, pos, blockState, fluidState);
	}

	/** A lighter fluid spreads over a denser one below instead of sinking into it. */
	@Override
	protected void spread(ServerLevel level, BlockPos pos, BlockState state, FluidState fluidState) {
		if (!fluidState.isEmpty()) {
			FluidState below = level.getFluidState(pos.below());
			if (!below.isEmpty() && !below.getType().isSame(this)
					&& DynamicFluids.density(below.getType()) > DynamicFluids.density(this)) {
				((FlowingFluidInvoker) this).littleChemistry$spreadToSides(level, pos, fluidState, state);
				return;
			}
		}
		super.spread(level, pos, state, fluidState);
	}

	/** Flowing down into a fluid it has a contact rule for makes that rule's block there, like lava into water. */
	@Override
	protected void spreadTo(LevelAccessor level, BlockPos pos, BlockState state, Direction direction, FluidState target) {
		DynamicFluidSpec spec = spec();
		FluidState existing = level.getFluidState(pos);
		if (spec != null && direction == Direction.DOWN && !existing.isEmpty() && !existing.getType().isSame(this)) {
			DynamicFluidContact contact = spec.contact(DynamicFluids.contactName(existing));
			Block result = contact == null ? null : contact.result(false) != null ? contact.result(false) : contact.result(true);
			if (result != null) {
				level.setBlock(pos, result.defaultBlockState(), Block.UPDATE_ALL);
				level.levelEvent(1501, pos, 0);
				return;
			}
		}
		super.spreadTo(level, pos, state, direction, target);
	}

	@Override
	public void randomTick(ServerLevel level, BlockPos pos, FluidState fluidState, RandomSource random) {
		DynamicContentDefinition definition = definition();
		if (definition == null) {
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			return;
		}
		if (definition.fluid().temperature() == DynamicFluidTemperature.HOT) spreadFire(level, pos, random);
		if (level.getFluidState(pos).getType().isSame(this)) {
			DynamicBehaviorRegistry.fluidRandomTick(new DynamicFluidContext(level, pos.immutable(), fluidState, definition),
					random);
		}
	}

	/** Lava's fire spread. */
	private static void spreadFire(ServerLevel level, BlockPos pos, RandomSource random) {
		if (!level.canSpreadFireAround(pos)) return;
		int passes = random.nextInt(3);
		if (passes > 0) {
			BlockPos testPos = pos;
			for (int pass = 0; pass < passes; pass++) {
				testPos = testPos.offset(random.nextInt(3) - 1, 1, random.nextInt(3) - 1);
				if (!level.isLoaded(testPos)) return;
				BlockState blockState = level.getBlockState(testPos);
				if (blockState.isAir()) {
					if (hasFlammableNeighbours(level, testPos)) {
						level.setBlockAndUpdate(testPos, BaseFireBlock.getState(level, testPos));
						return;
					}
				} else if (blockState.is(BlockTags.BLOCKS_LAVA_FIRE_SPREAD)) {
					return;
				}
			}
		} else {
			for (int i = 0; i < 3; i++) {
				BlockPos testPos = pos.offset(random.nextInt(3) - 1, 0, random.nextInt(3) - 1);
				if (!level.isLoaded(testPos)) return;
				if (level.isEmptyBlock(testPos.above()) && isFlammable(level, testPos)) {
					level.setBlockAndUpdate(testPos.above(), BaseFireBlock.getState(level, testPos));
				}
			}
		}
	}

	private static boolean hasFlammableNeighbours(LevelReader level, BlockPos pos) {
		for (Direction direction : Direction.values()) {
			if (isFlammable(level, pos.relative(direction))) return true;
		}
		return false;
	}

	private static boolean isFlammable(LevelReader level, BlockPos pos) {
		return (!level.isInsideBuildHeight(pos.getY()) || level.hasChunkAt(pos)) && level.getBlockState(pos).ignitedByLava();
	}

	@Override
	protected void entityInside(Level level, BlockPos pos, Entity entity, InsideBlockEffectApplier effects) {
		DynamicContentDefinition definition = definition();
		if (definition != null) DynamicFluidEffects.entityInside(level, pos, entity, effects, definition);
	}

	@Override
	public void animateTick(Level level, BlockPos pos, FluidState fluidState, RandomSource random) {
		DynamicFluidSpec spec = spec();
		if (spec == null) return;
		BlockPos above = pos.above();
		boolean openAbove = level.getBlockState(above).isAir();
		if (spec.particle() != null && openAbove && random.nextInt(40) == 0) {
			ParticleOptions particle = DynamicParticleType.vanilla(spec.particle());
			level.addParticle(particle, pos.getX() + random.nextDouble(), pos.getY() + fluidState.getOwnHeight(),
					pos.getZ() + random.nextDouble(), 0.0, 0.02, 0.0);
		}
		SoundEvent ambient = com.yeyito.littlechemistry.sound.DynamicSoundEvents.roleEvent(definition(),
				com.yeyito.littlechemistry.sound.DynamicSoundRole.FLUID_AMBIENT);
		if (ambient != null) {
			if (fluidState.isSource() && openAbove && random.nextInt(200) == 0) {
				level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, ambient, SoundSource.AMBIENT,
						0.6F + random.nextFloat() * 0.2F, 0.9F + random.nextFloat() * 0.2F, false);
			}
		} else if (spec.sound() == DynamicFluidSound.LAVA) {
			if (openAbove && random.nextInt(200) == 0) {
				level.playLocalSound(pos.getX(), pos.getY(), pos.getZ(), SoundEvents.LAVA_AMBIENT, SoundSource.AMBIENT,
						0.2F + random.nextFloat() * 0.2F, 0.9F + random.nextFloat() * 0.15F, false);
			}
		} else if (!fluidState.isSource() && !fluidState.getValue(FALLING) && random.nextInt(64) == 0) {
			level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.WATER_AMBIENT,
					SoundSource.AMBIENT, random.nextFloat() * 0.25F + 0.75F, random.nextFloat() + 0.5F, false);
		}
	}

	public static final class Flowing extends DynamicFluid {
		public Flowing(int slot) {
			super(slot);
		}

		@Override
		protected void createFluidStateDefinition(StateDefinition.Builder<Fluid, FluidState> builder) {
			super.createFluidStateDefinition(builder);
			builder.add(LEVEL);
		}

		@Override
		public int getAmount(FluidState fluidState) {
			return fluidState.getValue(LEVEL);
		}

		@Override
		public boolean isSource(FluidState fluidState) {
			return false;
		}
	}

	public static final class Source extends DynamicFluid {
		public Source(int slot) {
			super(slot);
		}

		@Override
		public int getAmount(FluidState fluidState) {
			return 8;
		}

		@Override
		public boolean isSource(FluidState fluidState) {
			return true;
		}
	}
}
