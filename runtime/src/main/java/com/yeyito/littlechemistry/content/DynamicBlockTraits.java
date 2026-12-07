package com.yeyito.littlechemistry.content;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Per-definition block traits vanilla reads from the block type, answered for the generated block at a position. */
public final class DynamicBlockTraits {
	private DynamicBlockTraits() {
	}

	public static boolean climbable(BlockGetter level, BlockPos position, BlockState state) {
		if (!state.is(DynamicContentObjects.BLOCK)) return false;
		DynamicContentDefinition definition = DynamicCarrierBlock.definition(level, position);
		return definition != null && definition.block() != null && definition.block().climbable();
	}

	/** The generated block's blast resistance, or -1 when {@code state} is not a generated block. */
	public static float blastResistance(BlockGetter level, BlockPos position, BlockState state) {
		if (DynamicContentObjects.BLOCK == null || !state.is(DynamicContentObjects.BLOCK)) return -1.0F;
		DynamicContentDefinition definition = DynamicCarrierBlock.definition(level, position);
		if (definition == null || definition.block() == null) return -1.0F;
		return definition.block().effectiveBlastResistance();
	}
}
