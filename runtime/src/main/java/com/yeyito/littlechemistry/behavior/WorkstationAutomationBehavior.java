package com.yeyito.littlechemistry.behavior;

import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Optional, read-only override for hopper, {@code WorldlyContainer}, and Fabric item-transfer access. {@code side} is
 * the face of the workstation the automation touches: {@code UP} for a hopper above, {@code DOWN} for a hopper below.
 *
 * <p>Without it, automation follows the vanilla furnace ({@code WorkstationAutomationDefaults}): hoppers and pipes take
 * only OUTPUT/BYPRODUCT/STORAGE slots (never inputs or fuel), the top face fills non-fuel slots, and the sides and
 * bottom fill FUEL slots when the station has any (with what burns, or more of what the slot holds). Implement this only for a different rule, and keep extraction to
 * finished results and emptied containers so a hopper below never drains what the station is working on.</p>
 */
public interface WorkstationAutomationBehavior extends DynamicBehavior {
	boolean canAutomateWorkstationSlot(DynamicWorkstationContext context, String slotId, ItemStack stack,
			WorkstationSlotAction action, @Nullable Direction side);
}
