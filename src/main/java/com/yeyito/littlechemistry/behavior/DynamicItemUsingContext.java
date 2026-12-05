package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Server context while a generated item with a {@code DynamicItemUse} component is being used. {@code ticksUsed}
 * counts from 0 at the first tick; {@code user.stopUsingItem()} ends the use early.
 */
public record DynamicItemUsingContext(
		ServerLevel level,
		LivingEntity user,
		ItemStack stack,
		DynamicContentDefinition definition,
		int ticksUsed
) {
}
