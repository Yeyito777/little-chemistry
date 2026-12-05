package com.yeyito.littlechemistry.behavior;

import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * Server: a block broken with this generated tool rolled {@code context.drops()} from its loot table (after silk touch,
 * fortune, and the loot conditions). Return what drops instead (auto-smelting, extra or rarer drops, fortune-like
 * multipliers); returning {@code context.drops()} after editing it is fine. Not called when the block drops nothing.
 */
public interface BlockDropsBehavior extends DynamicBehavior {
	List<ItemStack> blockDrops(DynamicBlockDropsContext context);
}
