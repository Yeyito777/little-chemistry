package com.yeyito.littlechemistry.viewer;

import com.yeyito.littlechemistry.crafting.RecipeIngredient;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Works out a recipe transfer on copies only: the station's input slots go back into the player's inventory, then each
 * placement takes one kind of matching stack from it. Nothing real changes until the caller applies a complete plan,
 * so a transfer that cannot finish leaves everything where it was.
 */
public record RecipeTransferPlan(int crafts, List<ItemStack> inventory, Map<Integer, ItemStack> slots,
		List<Integer> missing, Problem problem) {
	/** Player inventory slots that feed transfers: the hotbar (0-8) and main inventory (9-35). */
	public static final int INVENTORY_SLOTS = 36;

	public enum Problem {
		NONE,
		/** Some inputs are not in the inventory; {@link #missing} lists them. */
		MISSING,
		/** What is already in the station does not fit back into the inventory. */
		INVENTORY_FULL,
		/** A station slot refuses to give up what it holds (an invention in progress). */
		LOCKED
	}

	/** The station's menu slots as the planner sees them. */
	public interface Slots {
		ItemStack item(int slot);

		int capacity(int slot, ItemStack stack);

		boolean mayPlace(int slot, ItemStack stack);

		boolean mayPickup(int slot);
	}

	public boolean complete() {
		return problem == Problem.NONE;
	}

	/**
	 * Plans one craft, or with {@code max} as many as fit (up to the target's limit and every slot's capacity).
	 * {@code inventory} is the player's first {@link #INVENTORY_SLOTS} slots; it is not modified.
	 */
	public static RecipeTransferPlan plan(RecipeTransfer.Target target, ViewerSnapshot.Recipe recipe,
			List<ItemStack> inventory, Slots slots, boolean max) {
		int limit = max ? upperBound(target, recipe, inventory, slots) : 1;
		for (int crafts = limit; crafts > 1; crafts--) {
			RecipeTransferPlan plan = attempt(target, recipe, inventory, slots, crafts);
			if (plan.complete()) return plan;
		}
		return attempt(target, recipe, inventory, slots, 1);
	}

	/** Crafts can never exceed what the inventory and the station's own slots hold of each input. */
	private static int upperBound(RecipeTransfer.Target target, ViewerSnapshot.Recipe recipe, List<ItemStack> inventory,
			Slots slots) {
		int bound = target.maxCrafts();
		for (RecipeTransfer.Placement placement : target.placements()) {
			if (placement.single() || placement.minCrafts() > 1) continue;
			ViewerSnapshot.Slot input = recipe.inputs().get(placement.input());
			int available = 0;
			for (ItemStack stack : inventory) if (matches(input, stack)) available += stack.getCount();
			for (int slot : target.clear()) {
				ItemStack stack = slots.item(slot);
				if (matches(input, stack)) available += stack.getCount();
			}
			bound = Math.min(bound, available / Math.max(1, input.count()));
		}
		return Math.max(1, bound);
	}

	private static RecipeTransferPlan attempt(RecipeTransfer.Target target, ViewerSnapshot.Recipe recipe,
			List<ItemStack> source, Slots slots, int crafts) {
		List<ItemStack> inventory = new ArrayList<>(INVENTORY_SLOTS);
		for (int index = 0; index < INVENTORY_SLOTS; index++) {
			inventory.add(index < source.size() ? source.get(index).copy() : ItemStack.EMPTY);
		}
		Map<Integer, ItemStack> result = new LinkedHashMap<>();
		Problem problem = Problem.NONE;
		for (int slot : target.clear()) {
			ItemStack held = slots.item(slot);
			result.put(slot, ItemStack.EMPTY);
			if (held.isEmpty()) continue;
			if (!slots.mayPickup(slot)) return failed(crafts, Problem.LOCKED, List.of());
			if (!giveBack(inventory, held.copy())) problem = Problem.INVENTORY_FULL;
		}
		if (problem != Problem.NONE) return failed(crafts, problem, List.of());

		List<Integer> missing = new ArrayList<>();
		for (RecipeTransfer.Placement placement : target.placements()) {
			ViewerSnapshot.Slot input = recipe.inputs().get(placement.input());
			int amount = placement.amount(Math.max(1, input.count()), crafts);
			if (amount <= 0) continue;
			ItemStack taken = take(inventory, input, amount, placement.slot(), slots);
			if (taken.isEmpty()) missing.add(placement.input());
			else result.put(placement.slot(), taken);
		}
		if (!missing.isEmpty()) return failed(crafts, Problem.MISSING, missing);
		return new RecipeTransferPlan(crafts, inventory, result, List.of(), Problem.NONE);
	}

	private static RecipeTransferPlan failed(int crafts, Problem problem, List<Integer> missing) {
		return new RecipeTransferPlan(crafts, List.of(), Map.of(), List.copyOf(missing), problem);
	}

	/**
	 * Takes {@code amount} of one kind of matching stack, choosing the kind the inventory holds most of that the slot
	 * accepts in that amount. Main inventory is drawn from before the hotbar. Returns empty and changes nothing when no
	 * kind qualifies.
	 */
	private static ItemStack take(List<ItemStack> inventory, ViewerSnapshot.Slot input, int amount, int slot, Slots slots) {
		List<ItemStack> kinds = new ArrayList<>();
		List<Integer> totals = new ArrayList<>();
		for (int index : drawOrder()) {
			ItemStack stack = inventory.get(index);
			if (!matches(input, stack)) continue;
			int kind = kindOf(kinds, stack);
			if (kind < 0) {
				kinds.add(stack.copyWithCount(1));
				totals.add(stack.getCount());
			} else {
				totals.set(kind, totals.get(kind) + stack.getCount());
			}
		}
		int best = -1;
		for (int kind = 0; kind < kinds.size(); kind++) {
			if (totals.get(kind) < amount) continue;
			ItemStack placed = kinds.get(kind).copyWithCount(amount);
			if (amount > Math.min(slots.capacity(slot, placed), placed.getMaxStackSize())) continue;
			if (!slots.mayPlace(slot, placed)) continue;
			if (best < 0 || totals.get(kind) > totals.get(best)) best = kind;
		}
		if (best < 0) return ItemStack.EMPTY;
		ItemStack kind = kinds.get(best);
		int remaining = amount;
		for (int index : drawOrder()) {
			if (remaining == 0) break;
			ItemStack stack = inventory.get(index);
			if (stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack, kind)) continue;
			int used = Math.min(remaining, stack.getCount());
			stack.shrink(used);
			if (stack.isEmpty()) inventory.set(index, ItemStack.EMPTY);
			remaining -= used;
		}
		return kind.copyWithCount(amount);
	}

	private static int kindOf(List<ItemStack> kinds, ItemStack stack) {
		for (int index = 0; index < kinds.size(); index++) {
			if (ItemStack.isSameItemSameComponents(kinds.get(index), stack)) return index;
		}
		return -1;
	}

	private static int[] drawOrder() {
		int[] order = new int[INVENTORY_SLOTS];
		for (int index = 0; index < INVENTORY_SLOTS; index++) order[index] = (index + 9) % INVENTORY_SLOTS;
		return order;
	}

	/** Like Inventory#add: top up matching stacks first, then use the first empty slot. False when it does not all fit. */
	static boolean giveBack(List<ItemStack> inventory, ItemStack stack) {
		for (int index = 0; index < inventory.size() && !stack.isEmpty(); index++) {
			ItemStack existing = inventory.get(index);
			if (existing.isEmpty() || !ItemStack.isSameItemSameComponents(existing, stack)) continue;
			int room = existing.getMaxStackSize() - existing.getCount();
			if (room <= 0) continue;
			int moved = Math.min(room, stack.getCount());
			existing.grow(moved);
			stack.shrink(moved);
		}
		for (int index = 0; index < inventory.size() && !stack.isEmpty(); index++) {
			if (!inventory.get(index).isEmpty()) continue;
			inventory.set(index, stack.split(Math.min(stack.getCount(), stack.getMaxStackSize())));
		}
		return stack.isEmpty();
	}

	/** A recipe slot accepts any of its listed stacks under Little Chemistry's ingredient identity. */
	public static boolean matches(ViewerSnapshot.Slot input, ItemStack candidate) {
		if (candidate.isEmpty()) return false;
		for (ItemStack expected : input.stacks()) {
			if (RecipeIngredient.matches(expected, candidate)) return true;
		}
		return false;
	}
}
