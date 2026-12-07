package com.yeyito.littlechemistry.behavior;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Invoked on the server after a player broke a block with the enchanted item in the main hand. {@code state} is the
 * block that was there (the position is already air or its replacement); drops have already spawned.
 */
public interface EnchantmentBlockBrokenBehavior extends DynamicBehavior {
	void enchantmentBlockBroken(DynamicEnchantmentContext enchantment, BlockPos pos, BlockState state);
}
