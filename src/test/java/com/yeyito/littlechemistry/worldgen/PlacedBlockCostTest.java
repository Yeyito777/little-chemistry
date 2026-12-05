package com.yeyito.littlechemistry.worldgen;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

final class PlacedBlockCostTest {
	@Test
	void staticModelsGetAnElementBudgetNeverBelowTheOldLimit() {
		assertEquals(12F, PlacedBlockCost.maxPatchBlocksPerChunk(null, 1));
		assertEquals(12F, PlacedBlockCost.maxPatchBlocksPerChunk(null, 4));
		assertEquals(8F, PlacedBlockCost.maxPatchBlocksPerChunk(null, 6), 1e-4);
		assertEquals(3F, PlacedBlockCost.maxPatchBlocksPerChunk(null, 32));
		assertEquals(3F, PlacedBlockCost.maxPatchBlocksPerChunk(null, 256));
	}

	@Test
	void blocksDrawnOrRunEveryFrameKeepTheOldLimit() {
		assertEquals(3F, PlacedBlockCost.maxPatchBlocksPerChunk("its model has a moving rig", 1));
		assertNull(PlacedBlockCost.expensive(null, null, null, null, null));
		var table = DynamicWorldgenSpecTest.block("table", com.yeyito.littlechemistry.content.DynamicBlockShape.SLAB,
				DynamicWorldgenSpecTest.ORE, DynamicWorldgenSpec.natural());
		assertNull(PlacedBlockCost.expensive(table));
		assertEquals("it has no custom model", PlacedBlockCost.expensive(table.block(), null, null, null, null));
		assertEquals("its blockTick behavior runs every tick for every placed block", PlacedBlockCost.expensive(
				table.block(), table.blockModel(), null, null, """
						public final class GeneratedBehaviorImpl implements com.yeyito.littlechemistry.behavior.BlockTickBehavior {
						    public void blockTick(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos,
						            net.minecraft.world.level.block.state.BlockState state,
						            com.yeyito.littlechemistry.content.DynamicContentDefinition definition) {
						    }
						}
						"""));
	}

	@org.junit.jupiter.api.BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void theLoadCapCoversEveryVerifyBudget() {
		assertEquals(PlacedBlockCost.MAX_BAKED_BLOCKS_PER_CHUNK, DynamicWorldgenSpec.MAX_PLACED_BLOCKS_PER_CHUNK);
		for (int elements = 1; elements <= 256; elements++) {
			float limit = PlacedBlockCost.maxPatchBlocksPerChunk(null, elements);
			assertEquals(true, limit <= DynamicWorldgenSpec.MAX_PLACED_BLOCKS_PER_CHUNK && limit >= 3F, "" + elements);
		}
	}
}
