package com.yeyito.littlechemistry.content;

import net.minecraft.world.item.ItemStack;

/**
 * Furnace fuel of runtime carriers, which 26.3's per-item cooking-fuel component cannot express per definition, and
 * of any stack with the shared {@code fuel} trait (declared by an invention or given to one stack by behavior).
 */
public final class DynamicFuel {
	private DynamicFuel() {
	}

	/** Burn ticks for carrier stacks; null means an ordinary item whose native component stays authoritative. */
	public static Integer burnDuration(ItemStack stack) {
		if (DynamicContentObjects.CONTENT_ID == null) return null;
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		if (definition != null) {
			int ticks = definition.item() == null ? 0 : definition.item().fuelBurnTicks();
			return ticks > 0 ? ticks : traitFuel(stack);
		}
		if (DynamicContentObjects.isCarrierItem(stack.getItem())) return 0;
		var own = com.yeyito.littlechemistry.trait.DynamicTraits.COMPONENT == null ? null
				: stack.get(com.yeyito.littlechemistry.trait.DynamicTraits.COMPONENT);
		return own != null && own.has("fuel") ? traitFuel(stack) : null;
	}

	private static int traitFuel(ItemStack stack) {
		if (!com.yeyito.littlechemistry.trait.DynamicTraits.has(stack, "fuel")) return 0;
		String raw = com.yeyito.littlechemistry.trait.DynamicTraits.text(stack, "fuel");
		if (raw.isEmpty()) return 200;
		double ticks = com.yeyito.littlechemistry.trait.DynamicTraits.value(stack, "fuel");
		return (int) Math.max(0, Math.min(Integer.MAX_VALUE / 2, Math.round(ticks)));
	}
}
