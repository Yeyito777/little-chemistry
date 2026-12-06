package com.yeyito.littlechemistry.crafting.display;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TableDisplaySyncTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (Item item : new Item[] {Items.OAK_PLANKS, Items.STICK, Items.COAL, Items.COBBLESTONE}) {
			if (item.builtInRegistryHolder().areComponentsBound()) continue;
			item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
					.set(DataComponents.MAX_STACK_SIZE, 64).build());
		}
	}

	@Test
	void onlyNonEmptySlotsAreSentAsSingleCopies() {
		List<ItemStack> grid = new ArrayList<>();
		for (int slot = 0; slot < 9; slot++) grid.add(ItemStack.EMPTY);
		ItemStack planks = new ItemStack(Items.OAK_PLANKS, 12);
		grid.set(4, planks);
		grid.set(8, new ItemStack(Items.STICK));
		List<TableItemsPayload.Slot> items = TableDisplaySync.slots(grid, null);
		assertEquals(2, items.size());
		assertEquals(4, items.get(0).slot());
		assertEquals(1, items.get(0).stack().getCount(), "the count does not change the look");
		assertNotSame(planks, items.get(0).stack(), "sent stacks are copies: a payload is encoded off-thread");
		assertEquals(8, items.get(1).slot());
	}

	@Test
	void workstationGridsSendOnlyTheirGridSlots() {
		List<ItemStack> stacks = new ArrayList<>();
		for (int slot = 0; slot < 6; slot++) stacks.add(new ItemStack(Items.COBBLESTONE));
		List<TableItemsPayload.Slot> items = TableDisplaySync.slots(stacks, new int[] {1, 2, 4, 9});
		assertEquals(List.of(1, 2, 4), items.stream().map(TableItemsPayload.Slot::slot).toList(),
				"slots past the inventory are skipped");
	}

	@Test
	void countChangesAreNotResentButItemChangesAre() {
		List<TableItemsPayload.Slot> before = List.of(new TableItemsPayload.Slot(0, new ItemStack(Items.STICK)));
		List<TableItemsPayload.Slot> more = TableDisplaySync.slots(List.of(new ItemStack(Items.STICK, 5)), null);
		List<TableItemsPayload.Slot> other = TableDisplaySync.slots(List.of(new ItemStack(Items.COAL)), null);
		List<TableItemsPayload.Slot> moved = TableDisplaySync.slots(List.of(ItemStack.EMPTY, new ItemStack(Items.STICK)),
				null);
		assertTrue(TableDisplaySync.same(before, more));
		assertFalse(TableDisplaySync.same(before, other));
		assertFalse(TableDisplaySync.same(before, moved));
		assertFalse(TableDisplaySync.same(before, List.of()), "emptying a grid is sent");
	}

	@Test
	void nothingSentAndEmptyAreTheSame() {
		assertTrue(TableDisplaySync.same(null, List.of()), "an empty grid nobody was sent is not sent");
		assertFalse(TableDisplaySync.same(null, List.of(new TableItemsPayload.Slot(0, new ItemStack(Items.STICK)))));
	}
}
