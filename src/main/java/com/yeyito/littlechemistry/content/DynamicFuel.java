package com.yeyito.littlechemistry.content;

import net.minecraft.world.item.ItemStack;

/** Furnace fuel of runtime carriers, which 26.3's per-item cooking-fuel component cannot express per definition. */
public final class DynamicFuel {
	private DynamicFuel() {
	}

	/** Burn ticks for carrier stacks; null means an ordinary item whose native component stays authoritative. */
	public static Integer burnDuration(ItemStack stack) {
		if (DynamicContentObjects.CONTENT_ID == null) return null;
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null) {
			return definition.item() == null ? 0 : definition.item().fuelBurnTicks();
		}
		return DynamicContentObjects.isCarrierItem(stack.getItem()) ? 0 : null;
	}
}
