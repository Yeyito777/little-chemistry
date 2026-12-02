package com.yeyito.littlechemistry.viewer;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class RecipeViewerCheatsTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (Item item : List.of(Items.DIAMOND, Items.SHEARS)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
						.set(DataComponents.MAX_STACK_SIZE, item == Items.SHEARS ? 1 : 64).build());
			}
		}
	}

	@Test
	void countsAreClampedToTheStackLimit() {
		assertEquals(64, RecipeViewerCheats.validated(new ItemStack(Items.DIAMOND, 99)).getCount());
		assertEquals(1, RecipeViewerCheats.validated(new ItemStack(Items.SHEARS, 64)).getCount());
		assertEquals(1, RecipeViewerCheats.validated(new ItemStack(Items.DIAMOND, 1)).getCount());
	}

	@Test
	void emptyRequestsAreRefused() {
		assertTrue(RecipeViewerCheats.validated(ItemStack.EMPTY).isEmpty());
		assertTrue(RecipeViewerCheats.validated(null).isEmpty());
	}

	@Test
	void ordinaryComponentsSurvive() {
		ItemStack named = new ItemStack(Items.DIAMOND, 3);
		named.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Gem"));
		assertEquals("Gem", RecipeViewerCheats.validated(named).getHoverName().getString());
	}
}
