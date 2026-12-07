package com.yeyito.littlechemistry.content;

import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Tool;
import net.minecraft.world.level.block.Block;

/** Whether a tool mines a generated block for drops: the preferred tool kind, at or above the block's mining tier. */
public final class DynamicBlockMining {
	private DynamicBlockMining() {
	}

	public static boolean correctTool(DynamicBlockProperties block, ItemStack stack) {
		if (!block.preferredTool().matches(stack)) return false;
		return block.miningTier() == DynamicBreakingPower.NONE || tierAllows(block.miningTier(), toolTier(stack));
	}

	/** A tool of tier {@code tool} mines blocks needing {@code required} (gold counts as wood, copper as stone). */
	public static boolean tierAllows(DynamicBreakingPower required, DynamicBreakingPower tool) {
		return DynamicBlockRules.tierLevel(tool) >= DynamicBlockRules.tierLevel(required);
	}

	/**
	 * A tool's tier: a generated tool's breaking power, else the vanilla material whose "incorrect for" block tag the
	 * tool's own mining rules deny drops for (wood, stone, iron...). A tool without such a rule counts as netherite.
	 */
	public static DynamicBreakingPower toolTier(ItemStack stack) {
		if (stack.isEmpty()) return DynamicBreakingPower.NONE;
		DynamicContentDefinition generated = DynamicContentObjects.CONTENT_ID == null
				? null : DynamicContentObjects.definition(stack);
		if (generated != null && generated.item() != null && generated.item().tool() != DynamicTool.NONE) {
			return generated.item().breakingPower();
		}
		Tool tool = stack.get(DataComponents.TOOL);
		if (tool == null) return DynamicBreakingPower.NONE;
		for (Tool.Rule rule : tool.rules()) {
			if (rule.correctForDrops().orElse(true)) continue;
			TagKey<Block> denied = rule.blocks().unwrapKey().orElse(null);
			if (denied == null) continue;
			for (DynamicBreakingPower power : DynamicBreakingPower.values()) {
				if (denied.equals(power.incorrectBlocks())) return power;
			}
		}
		return DynamicBreakingPower.NETHERITE;
	}
}
