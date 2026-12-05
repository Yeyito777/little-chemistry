package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.transport.DynamicTransportSpec;
import com.yeyito.littlechemistry.transport.TransportBlockState;
import com.yeyito.littlechemistry.transport.TransportFluids;
import com.yeyito.littlechemistry.transport.TransportUnits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import org.jspecify.annotations.Nullable;

/**
 * Server-side access to one placed transport block's buffers. Charge is the shared energy unit; fluids are named
 * {@code water}, {@code lava}, a generated fluid's bucket content name, or a registry id; amounts are millibuckets.
 * Get one in any block callback with {@link #at(ServerLevel, BlockPos)}.
 */
public final class DynamicTransportContext {
	private final ServerLevel level;
	private final BlockPos position;
	private final DynamicBlockEntity blockEntity;
	private final DynamicContentDefinition definition;

	private DynamicTransportContext(ServerLevel level, BlockPos position, DynamicBlockEntity blockEntity,
			DynamicContentDefinition definition) {
		this.level = level;
		this.position = position.immutable();
		this.blockEntity = blockEntity;
		this.definition = definition;
	}

	/** The context of the generated transport block at a position, or null when there is none. */
	public static @Nullable DynamicTransportContext at(ServerLevel level, BlockPos position) {
		if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity blockEntity)) return null;
		DynamicContentDefinition definition = blockEntity.contentId() == null ? null
				: DynamicContentCatalog.find(blockEntity.contentId());
		if (definition == null || definition.transport() == null) return null;
		return new DynamicTransportContext(level, position, blockEntity, definition);
	}

	public ServerLevel level() { return level; }
	public BlockPos position() { return position; }
	public BlockState state() { return blockEntity.getBlockState(); }
	public DynamicContentDefinition definition() { return definition; }
	public long gameTime() { return level.getGameTime(); }

	/** The world direction the model's front (north) faces; NORTH for non-directional blocks. */
	public Direction facing() {
		return definition.block().directional() ? state().getValue(DynamicCarrierBlock.FACING) : Direction.NORTH;
	}

	/** Persistent, client-synchronized string state (key {@code visual} selects texture variants). */
	public DynamicBlockState persistentState() { return DynamicBlockState.at(level, position); }

	/** The block's storage or workstation inventory, or null. */
	public @Nullable Container inventory() {
		return blockEntity.isStorage() || blockEntity.isWorkstation() ? blockEntity : null;
	}

	/** Sets the light the block emits (0-15). */
	public void setLightLevel(int light) {
		int clamped = Math.clamp(light, 0, 15);
		BlockState state = state();
		if (state.getValue(DynamicCarrierBlock.LIGHT_LEVEL) != clamped) {
			level.setBlock(position, state.setValue(DynamicCarrierBlock.LIGHT_LEVEL, clamped),
					net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
		}
	}

	public Energy energy() {
		if (spec().energy() == null) throw new IllegalStateException(definition.name() + " has no energy buffer");
		return new Energy(blockEntity.transport());
	}

	public Tank tank() {
		if (spec().tank() == null) throw new IllegalStateException(definition.name() + " has no fluid tank");
		return new Tank(blockEntity.transport());
	}

	public boolean hasEnergy() { return spec().energy() != null; }
	public boolean hasTank() { return spec().tank() != null; }

	private DynamicTransportSpec spec() {
		return definition.transport();
	}

	/** The charge buffer. Networks fill and drain it through ports; behavior adds and uses charge directly. */
	public static final class Energy {
		private final TransportBlockState state;

		private Energy(TransportBlockState state) { this.state = state; }

		public long stored() { return state.charge(); }
		public long capacity() { return state.chargeCapacity(); }
		public long room() { return capacity() - stored(); }
		/** Adds up to {@code amount} (generation); returns what fit. */
		public long add(long amount) { return state.addCharge(amount); }
		/** Removes up to {@code amount}; returns what was removed. */
		public long take(long amount) { return state.takeCharge(amount); }
		/** Removes exactly {@code amount} if stored and returns true; otherwise changes nothing and returns false. */
		public boolean use(long amount) {
			if (amount < 0 || stored() < amount) return false;
			state.takeCharge(amount);
			return true;
		}
		public void set(long amount) { state.setCharge(amount); }
		/** Fill fraction 0..1. */
		public double fraction() { return capacity() == 0 ? 0 : (double) stored() / capacity(); }
	}

	/** The fluid tank, in millibuckets. */
	public static final class Tank {
		private final TransportBlockState state;

		private Tank(TransportBlockState state) { this.state = state; }

		/** The held fluid's name, or null when empty. */
		public @Nullable String fluid() { return state.tankFluidName(); }
		public boolean isEmpty() { return state.tankDroplets() == 0; }
		public long amountMb() { return TransportUnits.toMb(state.tankDroplets()); }
		public long capacityMb() { return TransportUnits.toMb(state.tankCapacityDroplets()); }
		public long roomMb() { return capacityMb() - amountMb(); }
		/** Adds up to {@code mb} of a named fluid when the tank is empty or holds it; returns millibuckets added. */
		public long fill(String fluid, long mb) {
			Fluid resolved = TransportFluids.resolve(fluid);
			if (resolved == null) throw new IllegalArgumentException("Unknown fluid: " + fluid);
			return TransportUnits.toMb(state.fill(resolved, TransportUnits.toDroplets(mb)));
		}
		/** Removes up to {@code mb}; returns millibuckets removed. */
		public long drain(long mb) { return TransportUnits.toMb(state.drain(TransportUnits.toDroplets(mb))); }
		/** Removes exactly {@code mb} of the named fluid (or any fluid when null) if present; true when it did. */
		public boolean use(@Nullable String fluid, long mb) {
			if (mb < 0 || amountMb() < mb || (fluid != null && !fluid.equals(fluid()))) return false;
			state.drain(TransportUnits.toDroplets(mb));
			return true;
		}
		/** Fill fraction 0..1. */
		public double fraction() {
			long capacity = state.tankCapacityDroplets();
			return capacity == 0 ? 0 : (double) state.tankDroplets() / capacity;
		}
	}
}
