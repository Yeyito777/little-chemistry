package com.yeyito.littlechemistry.gameplay.modifiers.wish;

import com.yeyito.littlechemistry.crafting.judge.Judgement;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class BenchWishCostTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (var item : List.of(Items.DIAMOND, Items.GHAST_TEAR, Items.REDSTONE)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
						.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 64).build());
			}
		}
	}

	@Test
	void takesExactlyTheCostAndKeepsTheRest() {
		ItemStack diamonds = new ItemStack(Items.DIAMOND, 64);
		ItemStack tears = new ItemStack(Items.GHAST_TEAR, 16);
		List<ItemStack> hands = List.of(diamonds, tears);
		List<ItemStack> taken = BenchWishes.takeCost(hands, List.of(new Judgement.Cost("minecraft:diamond", 3),
				new Judgement.Cost("minecraft:ghast_tear", 2)), true);
		assertNotNull(taken);
		assertEquals(61, diamonds.getCount());
		assertEquals(14, tears.getCount());
		assertEquals(3, taken.get(0).getCount());
		assertEquals(2, taken.get(1).getCount());
	}

	@Test
	void aCostTheHandsCannotCoverTakesNothing() {
		ItemStack diamonds = new ItemStack(Items.DIAMOND, 2);
		ItemStack tears = new ItemStack(Items.GHAST_TEAR, 16);
		List<ItemStack> hands = List.of(diamonds, tears);
		assertNull(BenchWishes.takeCost(hands, List.of(new Judgement.Cost("minecraft:ghast_tear", 1),
				new Judgement.Cost("minecraft:diamond", 3)), true));
		assertNull(BenchWishes.takeCost(hands, List.of(new Judgement.Cost("minecraft:redstone", 1)), true));
		assertEquals(2, diamonds.getCount());
		assertEquals(16, tears.getCount());
	}

	@Test
	void repeatedLinesAddUpAndSpanBothHands() {
		ItemStack main = new ItemStack(Items.DIAMOND, 3);
		ItemStack off = new ItemStack(Items.DIAMOND, 4);
		List<ItemStack> taken = BenchWishes.takeCost(List.of(main, off), List.of(new Judgement.Cost("minecraft:diamond", 2),
				new Judgement.Cost("minecraft:diamond", 3)), true);
		assertNotNull(taken);
		assertEquals(0, main.getCount());
		assertEquals(2, off.getCount());
		assertNull(BenchWishes.takeCost(List.of(new ItemStack(Items.DIAMOND, 2)),
				List.of(new Judgement.Cost("minecraft:diamond", 2), new Judgement.Cost("minecraft:diamond", 1)), true));
	}

	@Test
	void creativeChecksButKeeps() {
		ItemStack diamonds = new ItemStack(Items.DIAMOND, 5);
		assertNotNull(BenchWishes.takeCost(List.of(diamonds), List.of(new Judgement.Cost("minecraft:diamond", 5)), false));
		assertEquals(5, diamonds.getCount());
	}

	@Test
	void costReadsFromTheOffering() {
		String text = BenchWishes.costText(List.of(
				new Judgement.Cost("minecraft:diamond", 3), new Judgement.Cost("minecraft:ghast_tear", 2)),
				List.of(new ItemStack(Items.DIAMOND)));
		org.junit.jupiter.api.Assertions.assertTrue(text.startsWith("3 ") && text.endsWith(" + 2 minecraft:ghast_tear"), text);
		org.junit.jupiter.api.Assertions.assertFalse(text.startsWith("3  "), "never a blank name");
	}
}
