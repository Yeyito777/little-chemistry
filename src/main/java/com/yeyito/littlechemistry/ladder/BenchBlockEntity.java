package com.yeyito.littlechemistry.ladder;

import com.mojang.serialization.Codec;
import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import com.yeyito.littlechemistry.crafting.RecipeIngredient;
import com.yeyito.littlechemistry.crafting.SharedCraftingContainer;
import com.yeyito.littlechemistry.crafting.StationTableWork;
import com.yeyito.littlechemistry.transport.HostCharge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A bench's own state: its charge buffer (cables fill it through {@link HostCharge}) and, for the assembler, the
 * pattern its grid was last laid out in and an output buffer. As a container the assembler exposes its grid to hoppers
 * on the top and sides (an item goes only where the pattern wants it, evenly) and its output to hoppers below.
 */
public final class BenchBlockEntity extends BlockEntity implements WorldlyContainer {
	public static final int GRID = 9;
	public static final int OUTPUT = 9;
	private static final int[] GRID_SLOTS = {0, 1, 2, 3, 4, 5, 6, 7, 8};
	private static final int[] OUTPUT_SLOTS = {9, 10, 11, 12, 13, 14, 15, 16, 17};
	private static final int[] NO_SLOTS = {};
	private static final int PATTERN_CHECK_TICKS = 10;
	private static final int INSTANT_CRAFT_TICKS = 10;

	private long charge;
	private static final int BLOCKED_RETRY_TICKS = 20;
	private long blockedUntil;
	private final NonNullList<ItemStack> output = NonNullList.withSize(OUTPUT, ItemStack.EMPTY);
	private final NonNullList<ItemStack> pattern = NonNullList.withSize(GRID, ItemStack.EMPTY);
	private int ticks;
	private final HostCharge chargeView = new HostCharge() {
		@Override public long charge() { return charge; }
		@Override public long capacity() { return tier().capacity; }
		@Override public long maxInput() { return tier().maxInput; }
		@Override public long maxOutput() { return 0; }
		@Override public long add(long amount) {
			long added = Math.max(0, Math.min(amount, tier().capacity - charge));
			if (added > 0) {
				charge += added;
				markDirty();
			}
			return added;
		}
		@Override public long take(long amount) {
			long taken = Math.max(0, Math.min(amount, charge));
			if (taken > 0) {
				charge -= taken;
				markDirty();
			}
			return taken;
		}
	};

	public BenchBlockEntity(BlockPos position, BlockState state) {
		super(LadderBlocks.BENCH_ENTITY, position, state);
	}

	public LadderTier tier() {
		return getBlockState().getBlock() instanceof BenchBlock bench ? bench.tier() : LadderTier.POWERED_WORKBENCH;
	}

	public HostCharge chargeStorage() {
		return chargeView;
	}

	public void setCharge(long value) {
		charge = Math.max(0, Math.min(tier().capacity, value));
		markDirty();
	}

	/** Saves this block's own state without touching the grid (setChanged also tells the grid: hoppers grow its stacks). */
	private void markDirty() {
		super.setChanged();
	}

	private @Nullable SharedCraftingContainer grid() {
		AiCraftingManager manager = AiCraftingManager.active();
		if (manager == null || !(level instanceof ServerLevel serverLevel)) return null;
		return manager.table(serverLevel, worldPosition);
	}

	/** Keeps the cables beside it networked (after a restart) and, for the assembler, does its own work. */
	void serverTick(ServerLevel serverLevel) {
		if (++networkTicks % NETWORK_TICKS == Math.floorMod(worldPosition.hashCode(), NETWORK_TICKS)) {
			com.yeyito.littlechemistry.transport.Transport.keepNetworks(serverLevel, worldPosition,
					com.yeyito.littlechemistry.transport.DynamicTransportMedium.ENERGY);
		}
		if (tier().automated()) automationTick(serverLevel);
	}

	private static final int NETWORK_TICKS = 20;
	private int networkTicks;

	/** The assembler's own work: remember the pattern, keep its grid's work ticking, craft into the output. */
	void automationTick(ServerLevel serverLevel) {
		long started = System.nanoTime();
		try {
			automate(serverLevel);
		} finally {
			automationNanos += System.nanoTime() - started;
			automationTicks++;
		}
	}

	/** Assembler ticks and their nanoseconds since the last stats read. */
	static long automationNanos;
	static long automationTicks;
	static long craftNanos;
	static long crafts;

	static String automationStats() {
		String text = "assembler ticks: " + automationTicks + ", " + (automationTicks == 0 ? 0
				: automationNanos / automationTicks) + " ns each (" + crafts + " crafts, " + (crafts == 0 ? 0
				: craftNanos / crafts) + " ns each)";
		automationNanos = 0;
		automationTicks = 0;
		craftNanos = 0;
		crafts = 0;
		return text;
	}

	private void automate(ServerLevel serverLevel) {
		SharedCraftingContainer grid = grid();
		if (grid == null || grid.isLocked()) return;
		if (++ticks % PATTERN_CHECK_TICKS == 0 && !grid.isEmpty()) {
			// A grid being filled along the pattern needs no recipe lookup; a new layout is remembered.
			if (!hasPattern() || !partOfPattern(grid)) rememberPattern(serverLevel, grid);
			if (fillsPattern(grid)) StationTableWork.keepWorking(grid);
		}
		// Only a full pattern is crafted: hoppers fill a grid one item at a time, and a partial grid can match some
		// other recipe (one iron ingot is nine nuggets).
		if (grid.isEmpty() || !fillsPattern(grid) || ticks < blockedUntil) return;
		RecipeHolder<CraftingRecipe> recipe = patternRecipe(serverLevel, grid);
		if (recipe == null) {
			blockedUntil = ticks + BLOCKED_RETRY_TICKS;
			return;
		}
		StationTableWork.assume(grid, recipe);
		if (!StationTableWork.mayTake(grid)) return;
		// Results that need no work (vanilla ones) still take the assembler a moment each.
		if (StationTableWork.instant(grid) && ticks % INSTANT_CRAFT_TICKS != 0) return;
		long craftStarted = System.nanoTime();
		craftOnce(serverLevel, grid, recipe);
		craftNanos += System.nanoTime() - craftStarted;
		crafts++;
	}

	/**
	 * The recipe the full pattern makes, looked up once per pattern and recipe set: crafting lookups are costly with
	 * many AI recipes, and an assembler's grid is always its pattern when it crafts.
	 */
	private @Nullable RecipeHolder<CraftingRecipe> patternRecipe(ServerLevel serverLevel, SharedCraftingContainer grid) {
		Object manager = serverLevel.getServer().getRecipeManager();
		Object catalog = com.yeyito.littlechemistry.content.DynamicContentCatalog.definitions();
		long revision = com.yeyito.littlechemistry.station.CraftingDepth.revision();
		if (cachedRecipe != null && cachedManager == manager && cachedCatalog == catalog && cachedRevision == revision) {
			return cachedRecipe;
		}
		cachedRecipe = serverLevel.getServer().getRecipeManager()
				.getRecipeFor(RecipeType.CRAFTING, grid.asCraftInput(), serverLevel).orElse(null);
		cachedManager = manager;
		cachedCatalog = catalog;
		cachedRevision = revision;
		return cachedRecipe;
	}

	private @Nullable RecipeHolder<CraftingRecipe> cachedRecipe;
	private @Nullable Object cachedManager;
	private @Nullable Object cachedCatalog;
	private long cachedRevision;

	private void rememberPattern(ServerLevel serverLevel, SharedCraftingContainer grid) {
		if (grid.isEmpty()) return;
		RecipeHolder<CraftingRecipe> recipe = serverLevel.getServer().getRecipeManager()
				.getRecipeFor(RecipeType.CRAFTING, grid.asCraftInput(), serverLevel).orElse(null);
		if (recipe == null) return;
		boolean changed = false;
		for (int slot = 0; slot < GRID; slot++) {
			ItemStack item = grid.getItem(slot);
			ItemStack wanted = item.isEmpty() ? ItemStack.EMPTY : RecipeIngredient.normalize(item.copyWithCount(1));
			if (!RecipeIngredient.same(wanted, pattern.get(slot))) {
				pattern.set(slot, wanted);
				changed = true;
			}
		}
		if (changed) {
			cachedRecipe = null;
			markDirty();
		}
	}

	private boolean hasPattern() {
		for (ItemStack wanted : pattern) if (!wanted.isEmpty()) return true;
		return false;
	}

	/** Whether every item in the grid sits where the pattern wants it (a pattern being filled). */
	private boolean partOfPattern(SharedCraftingContainer grid) {
		for (int slot = 0; slot < GRID; slot++) {
			ItemStack item = grid.getItem(slot);
			if (item.isEmpty()) continue;
			ItemStack wanted = pattern.get(slot);
			if (ItemStack.isSameItemSameComponents(wanted, item)) continue;
			if (!RecipeIngredient.same(wanted, RecipeIngredient.normalize(item.copyWithCount(1)))) return false;
		}
		return true;
	}

	/** Whether the grid holds the whole remembered pattern (nothing is crafted before a pattern is remembered). */
	private boolean fillsPattern(SharedCraftingContainer grid) {
		if (!hasPattern()) return false;
		for (int slot = 0; slot < GRID; slot++) {
			if (pattern.get(slot).isEmpty() != grid.getItem(slot).isEmpty()) return false;
		}
		return partOfPattern(grid);
	}

	/** Crafts the grid's recipe once into the output buffer, leaving remainders (tools) in the grid. */
	private void craftOnce(ServerLevel serverLevel, SharedCraftingContainer grid, RecipeHolder<CraftingRecipe> recipe) {
		CraftingInput.Positioned positioned = grid.asPositionedCraftInput();
		CraftingInput input = positioned.input();
		ItemStack result = recipe.value().assemble(input);
		if (result.isEmpty() || !fits(result)) {
			// Output full (or no result): retry now and then, not with a recipe lookup every tick.
			blockedUntil = ticks + BLOCKED_RETRY_TICKS;
			return;
		}
		NonNullList<ItemStack> remainders = recipe.value().getRemainingItems(input);
		for (int y = 0; y < input.height(); y++) {
			for (int x = 0; x < input.width(); x++) {
				int slot = (positioned.top() + y) * 3 + positioned.left() + x;
				ItemStack remainder = remainders.get(y * input.width() + x);
				ItemStack current = grid.getItem(slot);
				if (!current.isEmpty()) {
					grid.removeItem(slot, 1);
					current = grid.getItem(slot);
				}
				if (remainder.isEmpty()) continue;
				if (current.isEmpty()) grid.setItem(slot, remainder);
				else if (ItemStack.isSameItemSameComponents(current, remainder)) {
					current.grow(remainder.getCount());
					grid.setChanged();
				} else if (!insert(remainder)) {
					Containers.dropItemStack(serverLevel, worldPosition.getX() + 0.5, worldPosition.getY() + 1,
							worldPosition.getZ() + 0.5, remainder);
				}
			}
		}
		insert(result);
		StationTableWork.taken(grid);
		markDirty();
	}

	private boolean fits(ItemStack stack) {
		int room = 0;
		for (ItemStack slot : output) {
			if (slot.isEmpty()) room += stack.getMaxStackSize();
			else if (ItemStack.isSameItemSameComponents(slot, stack)) room += slot.getMaxStackSize() - slot.getCount();
			if (room >= stack.getCount()) return true;
		}
		return false;
	}

	private boolean insert(ItemStack stack) {
		for (int slot = 0; slot < OUTPUT && !stack.isEmpty(); slot++) {
			ItemStack current = output.get(slot);
			if (!current.isEmpty() && ItemStack.isSameItemSameComponents(current, stack)) {
				int moved = Math.min(stack.getCount(), current.getMaxStackSize() - current.getCount());
				current.grow(moved);
				stack.shrink(moved);
			}
		}
		for (int slot = 0; slot < OUTPUT && !stack.isEmpty(); slot++) {
			if (output.get(slot).isEmpty()) {
				output.set(slot, stack.copy());
				stack.setCount(0);
			}
		}
		return stack.isEmpty();
	}

	/** Gives the output buffer to a player (sneak-use with an empty hand). */
	public int giveOutput(Player player) {
		int given = 0;
		for (int slot = 0; slot < OUTPUT; slot++) {
			ItemStack stack = output.get(slot);
			if (stack.isEmpty()) continue;
			given += stack.getCount();
			player.getInventory().placeItemBackInInventory(stack.copy(), net.minecraft.util.Prediction.SERVER_ONLY);
			output.set(slot, ItemStack.EMPTY);
		}
		if (given > 0) markDirty();
		return given;
	}

	public int outputCount() {
		int count = 0;
		for (ItemStack stack : output) count += stack.getCount();
		return count;
	}

	@Override
	public void preRemoveSideEffects(BlockPos position, BlockState state) {
		if (level != null) Containers.dropContents(level, position, output);
	}

	@Override
	protected void loadAdditional(ValueInput input) {
		super.loadAdditional(input);
		charge = input.read("charge", Codec.LONG).orElse(0L);
		output.clear();
		ContainerHelper.loadAllItems(input.childOrEmpty("output"), output);
		pattern.clear();
		ContainerHelper.loadAllItems(input.childOrEmpty("pattern"), pattern);
	}

	@Override
	protected void saveAdditional(ValueOutput output) {
		super.saveAdditional(output);
		output.store("charge", Codec.LONG, charge);
		ContainerHelper.saveAllItems(output.child("output"), this.output);
		ContainerHelper.saveAllItems(output.child("pattern"), pattern);
	}

	// ---- container: the assembler's grid (by pattern) and output, for hoppers and pipes ----

	@Override
	public int[] getSlotsForFace(Direction direction) {
		if (!tier().automated()) return NO_SLOTS;
		return direction == Direction.DOWN ? OUTPUT_SLOTS : GRID_SLOTS;
	}

	@Override
	public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction direction) {
		return direction != Direction.DOWN && canPlaceItem(slot, stack);
	}

	@Override
	public boolean canPlaceItem(int slot, ItemStack stack) {
		if (!tier().automated() || slot < 0 || slot >= GRID) return false;
		ItemStack wanted = pattern.get(slot);
		if (wanted.isEmpty() || !RecipeIngredient.same(wanted, RecipeIngredient.normalize(stack.copyWithCount(1)))) {
			return false;
		}
		SharedCraftingContainer grid = grid();
		if (grid == null || grid.isLocked()) return false;
		ItemStack current = grid.getItem(slot);
		if (current.getCount() >= current.getMaxStackSize()) return false;
		// Fill evenly: a slot takes more only when no other slot wanting the same item has fewer.
		for (int other = 0; other < GRID; other++) {
			if (other == slot || !RecipeIngredient.same(wanted, pattern.get(other))) continue;
			if (grid.getItem(other).getCount() < current.getCount()) return false;
		}
		return true;
	}

	@Override
	public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction direction) {
		return direction == Direction.DOWN && slot >= GRID;
	}

	@Override
	public int getContainerSize() {
		return tier().automated() ? GRID + OUTPUT : 0;
	}

	@Override
	public boolean isEmpty() {
		for (ItemStack stack : output) if (!stack.isEmpty()) return false;
		return true;
	}

	@Override
	public ItemStack getItem(int slot) {
		if (slot >= GRID && slot < GRID + OUTPUT) return output.get(slot - GRID);
		if (slot < 0 || slot >= GRID) return ItemStack.EMPTY;
		SharedCraftingContainer grid = grid();
		return grid == null ? ItemStack.EMPTY : grid.getItem(slot);
	}

	@Override
	public ItemStack removeItem(int slot, int count) {
		if (slot >= GRID && slot < GRID + OUTPUT) {
			ItemStack removed = ContainerHelper.removeItem(output, slot - GRID, count);
			if (!removed.isEmpty()) markDirty();
			return removed;
		}
		SharedCraftingContainer grid = grid();
		return grid == null || slot < 0 || slot >= GRID ? ItemStack.EMPTY : grid.removeItem(slot, count);
	}

	@Override
	public ItemStack removeItemNoUpdate(int slot) {
		if (slot >= GRID && slot < GRID + OUTPUT) return ContainerHelper.takeItem(output, slot - GRID);
		SharedCraftingContainer grid = grid();
		return grid == null || slot < 0 || slot >= GRID ? ItemStack.EMPTY : grid.removeItemNoUpdate(slot);
	}

	@Override
	public void setItem(int slot, ItemStack stack) {
		if (slot >= GRID && slot < GRID + OUTPUT) {
			output.set(slot - GRID, stack);
			markDirty();
			return;
		}
		SharedCraftingContainer grid = grid();
		if (grid != null && slot >= 0 && slot < GRID) grid.setItem(slot, stack);
	}

	@Override
	public void setChanged() {
		super.setChanged();
		SharedCraftingContainer grid = tier().automated() ? grid() : null;
		if (grid != null && !grid.isLocked()) grid.setChanged();
	}

	@Override
	public boolean stillValid(Player player) {
		return Container.stillValidBlockEntity(this, player);
	}

	@Override
	public void clearContent() {
		output.clear();
		markDirty();
	}
}
