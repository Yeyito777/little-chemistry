package com.yeyito.littlechemistry.behavior;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertSame;

class UseAirHeldItemTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (var item : java.util.List.of(Items.WATER_BUCKET, Items.LAVA_BUCKET)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
						.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 1).build());
			}
		}
	}

	@Test
	void plainSuccessNamesWhatTheBehaviorLeftInTheHand() {
		// The last bucket was used up and the behavior put the filled one in the hand.
		ItemStack filled = new ItemStack(Items.WATER_BUCKET);
		InteractionResult result = DynamicBehaviorRegistry.keepHeldItem(InteractionResult.SUCCESS, filled);
		assertSame(filled, ((InteractionResult.Success) result).heldItemTransformedTo());
		InteractionResult consumed = DynamicBehaviorRegistry.keepHeldItem(InteractionResult.CONSUME, filled);
		assertSame(filled, ((InteractionResult.Success) consumed).heldItemTransformedTo());
	}

	@Test
	void explicitTransformAndNonSuccessResultsAreKept() {
		ItemStack chosen = new ItemStack(Items.LAVA_BUCKET);
		InteractionResult explicit = InteractionResult.SUCCESS.heldItemTransformedTo(chosen);
		assertSame(chosen, ((InteractionResult.Success) DynamicBehaviorRegistry.keepHeldItem(
				explicit, new ItemStack(Items.WATER_BUCKET))).heldItemTransformedTo());
		assertSame(InteractionResult.PASS, DynamicBehaviorRegistry.keepHeldItem(InteractionResult.PASS, ItemStack.EMPTY));
		assertSame(InteractionResult.FAIL, DynamicBehaviorRegistry.keepHeldItem(InteractionResult.FAIL, ItemStack.EMPTY));
	}
}
