package com.yeyito.littlechemistry.client.viewer;

import com.yeyito.littlechemistry.viewer.ViewerSnapshot;
import com.yeyito.littlechemistry.viewer.ViewerSnapshotBuilder;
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

final class ClientRecipeIndexTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (Item item : List.of(Items.OAK_PLANKS, Items.STICK, Items.CRAFTING_TABLE, Items.FURNACE, Items.COAL,
				Items.RAW_IRON, Items.IRON_INGOT, Items.TORCH)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
						.set(DataComponents.MAX_STACK_SIZE, 64).build());
			}
		}
	}

	private static ClientRecipeIndex index() {
		ViewerSnapshotBuilder builder = new ViewerSnapshotBuilder();
		builder.category(ViewerSnapshotBuilder.CRAFTING, "Crafting", ViewerSnapshot.Layout.CRAFTING,
				new ItemStack(Items.CRAFTING_TABLE)).catalyst(new ItemStack(Items.CRAFTING_TABLE));
		builder.category(ViewerSnapshotBuilder.AI_CRAFTING, "AI Crafting", ViewerSnapshot.Layout.CRAFTING,
				new ItemStack(Items.CRAFTING_TABLE)).catalyst(new ItemStack(Items.CRAFTING_TABLE));
		builder.category(ViewerSnapshotBuilder.SMELTING, "Smelting", ViewerSnapshot.Layout.COOKING,
				new ItemStack(Items.FURNACE)).catalyst(new ItemStack(Items.FURNACE));
		ViewerSnapshot.Slot planks = ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.OAK_PLANKS)));
		ViewerSnapshot.Slot stick = ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.STICK)));
		builder.recipe(new ViewerSnapshot.Recipe("smelt", ViewerSnapshotBuilder.SMELTING, 0, 0,
				List.of(ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.RAW_IRON)))),
				List.of(ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.IRON_INGOT)))), 200, 0.7F, ""));
		builder.recipe(new ViewerSnapshot.Recipe("sticks", ViewerSnapshotBuilder.CRAFTING, 1, 2, List.of(planks, planks),
				List.of(ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.STICK, 4)))), 0, 0, ""));
		builder.recipe(new ViewerSnapshot.Recipe("torch", ViewerSnapshotBuilder.CRAFTING, 1, 2,
				List.of(ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.COAL))), stick),
				List.of(ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.TORCH, 4)))), 0, 0, ""));
		builder.recipe(new ViewerSnapshot.Recipe("ai", ViewerSnapshotBuilder.AI_CRAFTING, 1, 1, List.of(stick),
				List.of(ViewerSnapshot.Slot.of(List.of(new ItemStack(Items.TORCH)))), 0, 0, ""));
		return new ClientRecipeIndex(builder.build(3));
	}

	@Test
	void recipesForGroupsByCategoryInSnapshotOrder() {
		List<ClientRecipeIndex.Group> groups = index().recipesFor(new ItemStack(Items.TORCH));
		assertEquals(List.of(ViewerSnapshotBuilder.CRAFTING, ViewerSnapshotBuilder.AI_CRAFTING),
				groups.stream().map(group -> group.category().id()).toList());
		assertEquals("torch", groups.getFirst().recipes().getFirst().id());
	}

	@Test
	void usesIncludeIngredientRecipesOnly() {
		List<ClientRecipeIndex.Group> groups = index().usesOf(new ItemStack(Items.STICK));
		assertEquals(2, groups.size());
		assertEquals(1, groups.getFirst().recipes().size());
		assertTrue(index().usesOf(new ItemStack(Items.IRON_INGOT)).isEmpty());
	}

	@Test
	void usesOfACraftingStationListItsCategoriesFirst() {
		List<ClientRecipeIndex.Group> groups = index().usesOf(new ItemStack(Items.FURNACE));
		assertEquals(ViewerSnapshotBuilder.SMELTING, groups.getFirst().category().id());
		assertEquals(1, groups.getFirst().recipes().size());
		List<ClientRecipeIndex.Group> table = index().usesOf(new ItemStack(Items.CRAFTING_TABLE));
		assertEquals(List.of(ViewerSnapshotBuilder.CRAFTING, ViewerSnapshotBuilder.AI_CRAFTING),
				table.stream().map(group -> group.category().id()).toList());
		assertEquals(2, table.getFirst().recipes().size());
	}
}
