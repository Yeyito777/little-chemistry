package com.yeyito.littlechemistry.inventory;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventorySortingTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (var item : List.of(Items.STONE, Items.DIRT, Items.DIAMOND_SWORD)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
						.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, item == Items.DIAMOND_SWORD ? 1 : 64)
						.set(net.minecraft.core.component.DataComponents.ITEM_NAME,
								net.minecraft.network.chat.Component.literal(item.toString())).build());
			}
		}
	}

	@Test
	void mergesEqualStacksAndOrdersByItem() {
		List<ItemStack> sorted = InventorySorting.sorted(List.of(
				new ItemStack(Items.STONE, 40), ItemStack.EMPTY, new ItemStack(Items.DIRT, 3),
				new ItemStack(Items.STONE, 40), new ItemStack(Items.DIAMOND_SWORD), new ItemStack(Items.DIAMOND_SWORD)));
		assertEquals(5, sorted.size());
		assertEquals(Items.STONE, sorted.get(0).getItem());
		assertEquals(64, sorted.get(0).getCount());
		assertEquals(16, sorted.get(1).getCount());
		assertEquals(Items.DIRT, sorted.get(2).getItem());
		assertEquals(Items.DIAMOND_SWORD, sorted.get(3).getItem());
		assertEquals(Items.DIAMOND_SWORD, sorted.get(4).getItem());
	}

	@Test
	void sectionsAreStorageOnly() {
		SimpleContainer chest = new SimpleContainer(27);
		SimpleContainer small = new SimpleContainer(3);
		List<Slot> menuSlots = new ArrayList<>();
		for (int i = 0; i < 27; i++) menuSlots.add(new Slot(chest, i, 0, 0));
		for (int i = 0; i < 3; i++) menuSlots.add(new Slot(small, i, 0, 0));
		Slot special = new Slot(chest, 0, 0, 0) { };
		menuSlots.add(special);
		AbstractContainerMenu menu = new AbstractContainerMenu(null, 1) {
			{ menuSlots.forEach(this::addSlot); }
			@Override public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player p, int i) { return ItemStack.EMPTY; }
			@Override public boolean stillValid(net.minecraft.world.entity.player.Player p) { return true; }
		};
		assertEquals(27, InventorySorting.section(menu, menu.getSlot(5)).size());
		assertTrue(InventorySorting.section(menu, menu.getSlot(28)).isEmpty());
		assertTrue(InventorySorting.section(menu, special).isEmpty());
	}
}
