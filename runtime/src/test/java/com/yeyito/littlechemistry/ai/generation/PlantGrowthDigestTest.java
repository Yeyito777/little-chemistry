package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.content.DynamicContentType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The tree and growth-callback API reaches the model through worldgen.md, not every block's digest. */
class PlantGrowthDigestTest {
	@BeforeAll
	static void bootstrap() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void worldgenDigestListsTreesFruitAndTheCallback() {
		String digest = ApiDigest.worldgen();
		for (String name : List.of("PlantGrowthBehavior", "DynamicPlantGrowth", "DynamicTreeSpec", "DynamicFruitSpec",
				"growTree", "placeLeaves", "Canopy", "HARVEST")) {
			assertTrue(digest.contains(name), name + " in the worldgen digest:\n" + digest);
		}
		assertFalse(ApiDigest.forResult("block", "ordinary", DynamicContentType.BLOCK).contains("PlantGrowthBehavior"));
		String contract = WorldgenContract.document().content();
		assertTrue(contract.contains("growsIntoTree") && contract.contains("PlantGrowthBehavior"));
	}
}
