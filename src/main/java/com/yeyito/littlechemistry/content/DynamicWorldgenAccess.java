package com.yeyito.littlechemistry.content;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootParams;

import java.util.List;

/** The few package-private content operations natural world generation needs. */
public final class DynamicWorldgenAccess {
	private DynamicWorldgenAccess() {
	}

	/** Binds a freshly placed carrier block entity (in a world-generation region) to its content. */
	public static void initializeBlock(DynamicBlockEntity blockEntity, Identifier contentId) {
		blockEntity.initializeAssembly(contentId, net.minecraft.core.BlockPos.ZERO);
	}

	/** The block definition's own drop table, evaluated like a placed generated block. */
	public static List<ItemStack> drops(DynamicContentDefinition definition, LootParams.Builder params) {
		return DynamicBlockDropEvaluator.evaluate(definition, params);
	}
}
