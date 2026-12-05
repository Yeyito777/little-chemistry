package com.yeyito.littlechemistry.transport;

import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleVariantStorage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

import java.util.function.Supplier;

/**
 * Transport and connection state of one placed generated block: its charge, its tank, and its connected faces. Saved
 * with the block entity; the tank and connections also travel in the block-entity update packet for rendering.
 * Network membership is not saved: networks are rebuilt from the world.
 */
public final class TransportBlockState {
	static final String CHARGE = "lc_charge";
	static final String TANK_FLUID = "lc_tank_fluid";
	static final String TANK_AMOUNT = "lc_tank_amount";
	static final String LINKS = "lc_links";
	static final String EXTRACT = "lc_extract";

	private final Supplier<@Nullable DynamicTransportSpec> spec;
	private final Runnable changed;
	private long charge;
	private final Tank tank = new Tank();
	private @Nullable String tankFluidName;
	/** World-direction connection mask; -1 until computed. */
	private int links = -1;
	/** Per-segment extract valve of a pipe: -1 follows the definition, 0 closed, 1 open. */
	private int extract = -1;

	// Server runtime, never saved.
	boolean linksDirty = true;
	@Nullable Object catalogSeen;
	long nextLinkCheck;
	@Nullable TransportNetwork[] networks;
	int syncedTankLevel = -1;
	long nextTankSync;
	boolean tankChanged;
	/** Identity of each neighbour (by direction ordinal) when last seen; 0 = unknown. Shape-only changes keep it. */
	final int[] neighborPrints = new int[6];

	public TransportBlockState(Supplier<@Nullable DynamicTransportSpec> spec, Runnable changed) {
		this.spec = spec;
		this.changed = changed;
	}

	public @Nullable DynamicTransportSpec spec() {
		return spec.get();
	}

	public int links() {
		return links;
	}

	public void setLinks(int value) {
		links = value;
	}

	public int extractOverride() {
		return extract;
	}

	void setExtractOverride(int value) {
		if (value == extract) return;
		extract = value;
		changed.run();
	}

	// ---- energy ----

	public long charge() {
		return charge;
	}

	public long chargeCapacity() {
		DynamicTransportSpec current = spec();
		return current == null || current.energy() == null ? 0 : current.energy().capacity();
	}

	public void setCharge(long value) {
		long clamped = Math.clamp(value, 0, chargeCapacity());
		if (clamped == charge) return;
		charge = clamped;
		changed.run();
	}

	/** Adds up to {@code amount}; returns what fit. */
	public long addCharge(long amount) {
		if (amount <= 0) return 0;
		long added = Math.min(amount, chargeCapacity() - charge);
		if (added > 0) setCharge(charge + added);
		return Math.max(added, 0);
	}

	/** Removes up to {@code amount}; returns what was removed. */
	public long takeCharge(long amount) {
		if (amount <= 0) return 0;
		long taken = Math.min(amount, charge);
		if (taken > 0) setCharge(charge - taken);
		return taken;
	}

	// ---- fluid ----

	public Tank tank() {
		return tank;
	}

	public @Nullable String tankFluidName() {
		return tank.amount == 0 ? null : tankFluidName;
	}

	public long tankDroplets() {
		return tank.amount;
	}

	public long tankCapacityDroplets() {
		DynamicTransportSpec current = spec();
		return current == null || current.tank() == null ? 0 : current.tank().capacityDroplets();
	}

	/** Empties a tank whose fluid no longer resolves (a deleted generated fluid) or that lost its tank. */
	void validateTank() {
		if (tank.amount == 0) return;
		Fluid resolved = TransportFluids.resolve(tankFluidName);
		if (resolved == null || resolved != tank.variant.getFluid() || tankCapacityDroplets() == 0) {
			tank.variant = FluidVariant.blank();
			tank.amount = 0;
			tankFluidName = null;
			tankChanged = true;
			changed.run();
		} else if (tank.amount > tankCapacityDroplets()) {
			tank.amount = tankCapacityDroplets();
			tankChanged = true;
			changed.run();
		}
	}

	/** Direct fill by behavior or buckets; returns droplets added. */
	public long fill(Fluid fluid, long droplets) {
		if (droplets <= 0) return 0;
		String name = TransportFluids.name(fluid);
		DynamicTransportSpec current = spec();
		if (name == null || current == null || current.tank() == null || !TransportFluids.accepts(current.tank(), name)) {
			return 0;
		}
		if (tank.amount > 0 && !tank.variant.isOf(fluid)) return 0;
		long added = Math.min(droplets, tankCapacityDroplets() - tank.amount);
		if (added <= 0) return 0;
		if (tank.amount == 0) {
			tank.variant = FluidVariant.of(fluid);
			tankFluidName = name;
		}
		tank.amount += added;
		tankChanged = true;
		changed.run();
		return added;
	}

	/** Direct drain by behavior or buckets; returns droplets removed. */
	public long drain(long droplets) {
		if (droplets <= 0 || tank.amount == 0) return 0;
		long removed = Math.min(droplets, tank.amount);
		tank.amount -= removed;
		if (tank.amount == 0) {
			tank.variant = FluidVariant.blank();
			tankFluidName = null;
		}
		tankChanged = true;
		changed.run();
		return removed;
	}

	public @Nullable Fluid tankFluid() {
		return tank.amount == 0 ? null : tank.variant.getFluid();
	}

	// ---- persistence ----

	public void save(ValueOutput output) {
		if (charge > 0) output.putLong(CHARGE, charge);
		if (tank.amount > 0 && tankFluidName != null) {
			output.putString(TANK_FLUID, tankFluidName);
			output.putLong(TANK_AMOUNT, tank.amount);
		}
		if (links >= 0) output.putInt(LINKS, links);
		if (extract >= 0) output.putInt(EXTRACT, extract);
	}

	public void load(ValueInput input) {
		charge = Math.max(0, input.getLongOr(CHARGE, 0));
		tankFluidName = input.getString(TANK_FLUID).orElse(null);
		long amount = Math.max(0, input.getLongOr(TANK_AMOUNT, 0));
		Fluid fluid = TransportFluids.resolve(tankFluidName);
		if (fluid == null || amount == 0) {
			tank.variant = FluidVariant.blank();
			tank.amount = 0;
			tankFluidName = null;
		} else {
			tank.variant = FluidVariant.of(fluid);
			tank.amount = amount;
		}
		links = input.getIntOr(LINKS, -1);
		extract = input.getIntOr(EXTRACT, -1);
		linksDirty = true;
		tankChanged = true;
		syncedTankLevel = -1;
	}

	/** What clients need to draw the block: tank contents and connected faces. */
	public void writeClient(CompoundTag tag) {
		if (tank.amount > 0 && tankFluidName != null) {
			tag.putString(TANK_FLUID, tankFluidName);
			tag.putLong(TANK_AMOUNT, tank.amount);
		}
		if (links >= 0) tag.putInt(LINKS, links);
	}

	/** Fabric storage view of the tank; port sidedness is applied by {@link TransportStorages}. */
	public final class Tank extends SingleVariantStorage<FluidVariant> {
		@Override
		protected FluidVariant getBlankVariant() {
			return FluidVariant.blank();
		}

		@Override
		protected long getCapacity(FluidVariant variant) {
			return tankCapacityDroplets();
		}

		@Override
		protected boolean canInsert(FluidVariant variant) {
			DynamicTransportSpec current = spec();
			if (current == null || current.tank() == null) return false;
			String name = TransportFluids.name(variant.getFluid());
			return name != null && TransportFluids.accepts(current.tank(), name)
					&& TransportFluids.resolve(name) == variant.getFluid() && variant.getComponents().isEmpty();
		}

		@Override
		protected void onFinalCommit() {
			tankFluidName = amount == 0 ? null : TransportFluids.name(variant.getFluid());
			if (amount == 0) variant = FluidVariant.blank();
			tankChanged = true;
			changed.run();
		}
	}
}
