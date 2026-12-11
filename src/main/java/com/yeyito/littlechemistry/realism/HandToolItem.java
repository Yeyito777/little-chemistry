package com.yeyito.littlechemistry.realism;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import org.jspecify.annotations.Nullable;

/**
 * A hand tool used up a little by crafting: as an ingredient it stays in its grid slot with one more point of damage,
 * and breaks (leaves nothing) on its last point. Works for every crafting recipe through Fabric's stack-aware
 * crafting remainder, so data recipes only list the tool as an ingredient.
 */
public final class HandToolItem extends Item {
	public HandToolItem(Properties properties) {
		super(properties);
	}

	@Override
	public @Nullable ItemStackTemplate getCraftingRemainder(ItemStack stack) {
		return ToolWear.remainder(stack);
	}
}
