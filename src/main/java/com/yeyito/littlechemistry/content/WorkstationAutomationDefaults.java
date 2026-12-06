package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.WorkstationSlotAction;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Which workstation slots hoppers, pipes, and other automation may use when the invention declares no
 * {@code WorkstationAutomationBehavior}, following the vanilla furnace:
 * <ul>
 *   <li>extraction (a hopper below, a pipe) takes only results: {@code OUTPUT}, {@code BYPRODUCT}, and {@code STORAGE}
 *   slots, plus an empty bucket left in a {@code FUEL} slot by lava, through the bottom; never inputs or fuel;</li>
 *   <li>insertion from above fills the non-fuel slots (input, catalyst, custom, storage);</li>
 *   <li>insertion from a side or from below fills {@code FUEL} slots when the station has any, with what burns or with
 *   more of what the fuel slot already holds (so non-fuel never jams it), else the same slots as from above;</li>
 *   <li>insertion with no face (a generic transfer) may fill any non-output slot.</li>
 * </ul>
 * Output roles never accept automation. The player rule of each slot still applies on top of this.
 */
public final class WorkstationAutomationDefaults {
	private WorkstationAutomationDefaults() {
	}

	/** @param inSlot what the slot holds now */
	public static boolean allows(List<DynamicWorkstationSlot> slots, int index, ItemStack stack, ItemStack inSlot,
			WorkstationSlotAction action, @Nullable Direction side) {
		boolean fuelLike = action == WorkstationSlotAction.INSERT && (burnable(stack)
				|| !inSlot.isEmpty() && ItemStack.isSameItemSameComponents(inSlot, stack));
		return allows(slots, index, stack.is(Items.BUCKET), fuelLike, action, side);
	}

	/**
	 * @param emptyBucket the stack is an empty bucket (what lava fuel leaves behind)
	 * @param fuelLike the stack burns, or tops up what the slot already holds (a fuel slot holding lapis or water)
	 */
	static boolean allows(List<DynamicWorkstationSlot> slots, int index, boolean emptyBucket, boolean fuelLike,
			WorkstationSlotAction action, @Nullable Direction side) {
		if (index < 0 || index >= slots.size()) return false;
		DynamicWorkstationSlotRole role = slots.get(index).role();
		if (action == WorkstationSlotAction.EXTRACT) {
			if (role.isOutput() || role == DynamicWorkstationSlotRole.STORAGE) return true;
			return role == DynamicWorkstationSlotRole.FUEL && side == Direction.DOWN && emptyBucket;
		}
		if (role.isOutput()) return false;
		if (side == null) return true;
		boolean fuel = role == DynamicWorkstationSlotRole.FUEL;
		if (side == Direction.UP && has(slots, false)) return !fuel;
		return has(slots, true) ? fuel && fuelLike : true;
	}

	/** Furnace fuel: the cooking-fuel component, or a generated item's own burn time. */
	private static boolean burnable(ItemStack stack) {
		Integer generated = DynamicFuel.burnDuration(stack);
		return generated != null ? generated > 0 : stack.has(DataComponents.COOKING_FUEL);
	}

	/** Whether the station has an insertable slot that is ({@code fuel}) or is not a fuel slot. */
	private static boolean has(List<DynamicWorkstationSlot> slots, boolean fuel) {
		for (DynamicWorkstationSlot slot : slots) {
			if (slot.role().isOutput()) continue;
			if ((slot.role() == DynamicWorkstationSlotRole.FUEL) == fuel) return true;
		}
		return false;
	}
}
