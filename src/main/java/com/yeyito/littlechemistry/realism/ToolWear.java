package com.yeyito.littlechemistry.realism;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import org.jspecify.annotations.Nullable;

/** One craft's wear on a hand tool. Kept apart from {@link HandTools} so it needs no registered items. */
public final class ToolWear {
	private ToolWear() {
	}

	/** What a tool leaves in its slot after one craft: itself one damage worse, or nothing when it breaks. */
	public static @Nullable ItemStackTemplate remainder(ItemStack stack) {
		ItemStack worn = worn(stack);
		return worn.isEmpty() ? null : ItemStackTemplate.fromNonEmptyStack(worn);
	}

	/** A single tool copied from {@code stack} with one more damage; empty when that was its last point. */
	public static ItemStack worn(ItemStack stack) {
		if (stack.isEmpty()) return ItemStack.EMPTY;
		ItemStack copy = stack.copyWithCount(1);
		if (!copy.isDamageableItem()) return copy;
		int damage = copy.getDamageValue() + 1;
		if (damage >= copy.getMaxDamage()) return ItemStack.EMPTY;
		copy.setDamageValue(damage);
		return copy;
	}
}
