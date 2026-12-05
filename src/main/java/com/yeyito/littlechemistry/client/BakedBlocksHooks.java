package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Entry points for the section-compiler mixin (meshing threads). */
public final class BakedBlocksHooks {
	private BakedBlocksHooks() {
	}

	public static void compileStarted() {
		BakedBlocks.BakeStats.compileStarted();
	}

	public static void compileFinished(long sectionKey) {
		BakedBlocks.BakeStats.compileFinished(sectionKey);
	}

	/** True when this block entity's look is wholly in the section mesh, so the renderer need not visit it. */
	public static boolean leaveOut(BlockEntity blockEntity) {
		if (!(blockEntity instanceof DynamicBlockEntity)) return false;
		BakedBlocks.BakeStats.blockEntityCompiled();
		if (BakedBlocks.needsRenderer(blockEntity)) return false;
		BakedBlocks.BakeStats.BLOCKS_SKIPPED_FROM_RENDERER.incrementAndGet();
		return true;
	}
}
