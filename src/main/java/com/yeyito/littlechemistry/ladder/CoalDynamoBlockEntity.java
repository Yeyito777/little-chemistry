package com.yeyito.littlechemistry.ladder;

import com.mojang.serialization.Codec;
import com.yeyito.littlechemistry.content.DynamicFuel;
import com.yeyito.littlechemistry.transport.DynamicTransportMedium;
import com.yeyito.littlechemistry.transport.HostCharge;
import com.yeyito.littlechemistry.transport.Transport;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.yeyito.littlechemistry.ladder.mixin.FurnaceBurnInvoker;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * The dynamo's firebox and charge buffer. One fuel item burns for its furnace burn time and makes {@link #OUTPUT}
 * charge each tick it burns (coal: 80 s, 16,000 charge). Output is deliberately modest: one dynamo keeps a Powered
 * Workbench (8 a tick) running, not a Precision Fabricator (24).
 */
public final class CoalDynamoBlockEntity extends BlockEntity implements WorldlyContainer {
	public static final long OUTPUT = 10;
	public static final long CAPACITY = 8_000;
	public static final long MAX_OUTPUT = 64;
	private static final int NETWORK_TICKS = 20;
	private static final int[] SLOTS = {0};

	private final NonNullList<ItemStack> fuel = NonNullList.withSize(1, ItemStack.EMPTY);
	private long charge;
	private int burnLeft;
	private int burnTotal;
	private int ticks;
	private final HostCharge chargeView = new HostCharge() {
		@Override public long charge() { return charge; }
		@Override public long capacity() { return CAPACITY; }
		@Override public long maxInput() { return 0; }
		@Override public long maxOutput() { return MAX_OUTPUT; }
		@Override public long add(long amount) { return 0; }
		@Override public long take(long amount) {
			long taken = Math.max(0, Math.min(amount, charge));
			if (taken > 0) {
				charge -= taken;
				setChanged();
			}
			return taken;
		}
	};

	public CoalDynamoBlockEntity(BlockPos position, BlockState state) {
		super(PowerBlocks.DYNAMO_ENTITY, position, state);
	}

	public HostCharge chargeStorage() {
		return chargeView;
	}

	void serverTick(ServerLevel level, BlockPos position, BlockState state) {
		if (++ticks % NETWORK_TICKS == Math.floorMod(position.hashCode(), NETWORK_TICKS)) {
			Transport.keepNetworks(level, position, DynamicTransportMedium.ENERGY);
		}
		boolean room = charge + OUTPUT <= CAPACITY;
		if (burnLeft == 0 && room && !fuel.get(0).isEmpty()) {
			int duration = burnDuration(fuel.get(0));
			if (duration > 0) {
				burnLeft = burnTotal = duration;
				fuel.get(0).shrink(1);
				setChanged();
			}
		}
		// A full buffer banks the fire: the burn pauses instead of wasting fuel.
		if (burnLeft > 0 && room) {
			burnLeft--;
			charge += OUTPUT;
			if (ticks % 20 == 0) setChanged();
		}
		boolean lit = burnLeft > 0 && room;
		if (state.getValue(CoalDynamoBlock.LIT) != lit) {
			level.setBlock(position, state.setValue(CoalDynamoBlock.LIT, lit), Block.UPDATE_ALL);
		}
	}

	boolean isFuel(ItemStack stack) {
		return burnDuration(stack) > 0 && stack.getItem().getCraftingRemainder() == null;
	}

	private int burnDuration(ItemStack stack) {
		if (stack.isEmpty()) return 0;
		Integer generated = DynamicFuel.burnDuration(stack);
		if (generated != null) return Math.max(0, generated);
		if (!(level instanceof ServerLevel server)) return stack.has(DataComponents.COOKING_FUEL) ? 1 : 0;
		if (!stack.has(DataComponents.COOKING_FUEL)) return 0;
		// The furnace's own reading of the fuel component (it resolves the data-driven burn time).
		if (furnace == null || furnace.getLevel() != server) {
			furnace = new FurnaceBlockEntity(worldPosition, Blocks.FURNACE.defaultBlockState());
			furnace.setLevel(server);
		}
		return Math.max(0, ((FurnaceBurnInvoker) furnace).littleChemistry$burnDuration(server, stack));
	}

	private @Nullable FurnaceBlockEntity furnace;

	/** Moves fuel from a held stack into the firebox; returns how many went in. */
	int addFuel(ItemStack held, boolean creative) {
		ItemStack current = fuel.get(0);
		if (!current.isEmpty() && !ItemStack.isSameItemSameComponents(current, held)) return 0;
		int room = (current.isEmpty() ? held.getMaxStackSize() : current.getMaxStackSize() - current.getCount());
		int moved = Math.min(room, held.getCount());
		if (moved <= 0) return 0;
		if (current.isEmpty()) fuel.set(0, held.copyWithCount(moved));
		else current.grow(moved);
		if (!creative) held.shrink(moved);
		setChanged();
		return moved;
	}

	String status() {
		ItemStack current = fuel.get(0);
		String fire = burnLeft > 0 ? "burning, " + (burnLeft + 19) / 20 + " s left" : "cold";
		return "Coal Dynamo: " + charge + "/" + CAPACITY + " charge, " + fire + ", "
				+ (current.isEmpty() ? "no fuel" : current.getCount() + " " + current.getHoverName().getString())
				+ " (makes " + OUTPUT + " charge/tick)";
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		charge = input.read("charge", Codec.LONG).orElse(0L);
		burnLeft = input.read("burn_left", Codec.INT).orElse(0);
		burnTotal = input.read("burn_total", Codec.INT).orElse(0);
		fuel.clear();
		ContainerHelper.loadAllItems(input.childOrEmpty("fuel"), fuel);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("charge", Codec.LONG, charge);
		output.store("burn_left", Codec.INT, burnLeft);
		output.store("burn_total", Codec.INT, burnTotal);
		ContainerHelper.saveAllItems(output.child("fuel"), fuel);
	}

	// ---- container: the fuel slot, for hoppers from any side ----

	@Override
	public int[] getSlotsForFace(Direction side) {
		return SLOTS;
	}

	@Override
	public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction direction) {
		return canPlaceItem(slot, stack);
	}

	@Override
	public boolean canPlaceItem(int slot, ItemStack stack) {
		return slot == 0 && isFuel(stack);
	}

	@Override
	public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction direction) {
		return false;
	}

	@Override
	public int getContainerSize() {
		return 1;
	}

	@Override
	public boolean isEmpty() {
		return fuel.get(0).isEmpty();
	}

	@Override
	public ItemStack getItem(int slot) {
		return slot == 0 ? fuel.get(0) : ItemStack.EMPTY;
	}

	@Override
	public ItemStack removeItem(int slot, int count) {
		ItemStack removed = ContainerHelper.removeItem(fuel, slot, count);
		if (!removed.isEmpty()) setChanged();
		return removed;
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		return ContainerHelper.takeItem(fuel, slot);
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		if (slot != 0) return;
		fuel.set(0, stack);
		setChanged();
	}

	@Override
	public boolean stillValid(Player player) {
		return false;
	}

	@Override
	public void clearContent() {
		fuel.clear();
	}
}
