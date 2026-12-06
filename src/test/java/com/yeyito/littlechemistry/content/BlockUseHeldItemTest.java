package com.yeyito.littlechemistry.content;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class BlockUseHeldItemTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (var item : java.util.List.of(Items.LAVA_BUCKET)) { // its vanilla stack size; never rebind shared items
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
						.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 1).build());
			}
		}
	}

	@Test
	void aSingleBucketFilledFromATankEndsUpInTheHand() {
		// The last empty bucket was used up; vanilla ignores heldItemTransformedTo on block use, so the block must apply it.
		ItemStack usedUp = ItemStack.EMPTY;
		ItemStack lava = new ItemStack(Items.LAVA_BUCKET);
		assertSame(lava, DynamicCarrierBlock.handReplacement(InteractionResult.SUCCESS.heldItemTransformedTo(lava), usedUp));
	}

	@Test
	void aStackThatStaysInTheHandAndOtherResultsChangeNothing() {
		ItemStack buckets = new ItemStack(Items.LAVA_BUCKET);
		assertNull(DynamicCarrierBlock.handReplacement(InteractionResult.SUCCESS.heldItemTransformedTo(buckets), buckets));
		assertNull(DynamicCarrierBlock.handReplacement(InteractionResult.SUCCESS, buckets));
		assertNull(DynamicCarrierBlock.handReplacement(InteractionResult.PASS, buckets));
		assertNull(DynamicCarrierBlock.handReplacement(InteractionResult.FAIL, buckets));
	}
}
