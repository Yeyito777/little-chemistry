package com.yeyito.littlechemistry.crafting;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;

import java.util.List;

/** What a consumed generated ingredient leaves behind: its {@code little_chemistry:craft_remainder}, once per item. */
public final class IngredientRemainders {
	private IngredientRemainders() {
	}

	/**
	 * Consumes {@code count} of {@code slots[index]} and leaves the remainders: in the emptied slot (up to
	 * {@code slotLimit} per stack), the rest appended to {@code leftovers} for the caller to drop.
	 */
	public static void consume(List<ItemStack> slots, int index, int count, int slotLimit, List<ItemStack> leftovers) {
		ItemStack stack = slots.get(index);
		ItemStackTemplate template = DynamicContentObjects.CRAFT_REMAINDER == null
				? null : stack.get(DynamicContentObjects.CRAFT_REMAINDER);
		stack.shrink(count);
		if (template == null) return;
		int remaining = count * Math.max(1, template.count());
		while (remaining > 0) {
			ItemStack remainder = template.create();
			int size = Math.min(remaining, remainder.getMaxStackSize());
			remainder.setCount(size);
			remaining -= size;
			ItemStack occupant = slots.get(index);
			int limit = Math.min(remainder.getMaxStackSize(), slotLimit);
			if (occupant.isEmpty() && size <= limit) {
				slots.set(index, remainder);
			} else if (ItemStack.isSameItemSameComponents(occupant, remainder) && occupant.getCount() + size <= limit) {
				occupant.grow(size);
			} else {
				leftovers.add(remainder);
			}
		}
	}
}
