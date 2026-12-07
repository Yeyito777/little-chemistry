package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorRegistry;
import com.yeyito.littlechemistry.content.DynamicBlockMining;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/** Mining, sound, and break rules natural forms share with the generated block they stand for. */
final class NaturalBlockRules {
	private NaturalBlockRules() {
	}

	/** The generated block's hardness, preferred tool, and tool requirement, with the tool's real speed. */
	static float destroyProgress(@Nullable DynamicContentDefinition definition, BlockState state, Player player) {
		if (definition == null || definition.block() == null) return 1.0F;
		DynamicBlockProperties properties = definition.block();
		if (properties.hardness() < 0) return 0.0F;
		if (properties.hardness() == 0) return 1.0F;
		boolean rightKind = properties.preferredTool().matches(player.getMainHandItem());
		boolean correctTool = DynamicBlockMining.correctTool(properties, player.getMainHandItem());
		float speed = rightKind ? player.getDestroySpeed(toolProxy(properties, state)) : 1.0F;
		int divisor = !properties.requiresCorrectTool() || correctTool ? 30 : 100;
		return speed / properties.hardness() / divisor;
	}

	/** A vanilla block mined fastest by the preferred tool, so efficiency, haste, and tool tiers apply as usual. */
	private static BlockState toolProxy(DynamicBlockProperties properties, BlockState fallback) {
		return switch (properties.preferredTool()) {
			case PICKAXE -> Blocks.STONE.defaultBlockState();
			case AXE -> Blocks.OAK_PLANKS.defaultBlockState();
			case SHOVEL -> Blocks.DIRT.defaultBlockState();
			case HOE -> Blocks.HAY_BLOCK.defaultBlockState();
			case SWORD -> Blocks.COBWEB.defaultBlockState();
			case NONE -> fallback;
		};
	}

	static @Nullable SoundType sound(@Nullable DynamicContentDefinition definition) {
		return definition == null || definition.block() == null ? null : definition.block().material().soundType();
	}

	/** True when the tool may harvest the block (no drops otherwise, like an ore mined by hand). */
	static boolean harvests(@Nullable DynamicContentDefinition definition, ItemStack tool) {
		return definition == null || definition.block() == null || !definition.block().requiresCorrectTool()
				|| DynamicBlockMining.correctTool(definition.block(), tool);
	}

	static void broken(@Nullable DynamicContentDefinition definition, ServerLevel level, ServerPlayer player, BlockPos position,
			BlockState state, ItemStack tool) {
		if (definition != null) DynamicBehaviorRegistry.brokenBlock(definition, level, player, position, state, tool);
	}
}
