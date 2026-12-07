package com.yeyito.littlechemistry.content;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Two inventions on one carrier item are different items; one invention in different states is the same item. */
class SameItemTest {
	private static DataComponentType<Identifier> previous;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (var item : List.of(Items.PRISMARINE_SHARD, Items.RABBIT_HIDE)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
						.set(DataComponents.MAX_STACK_SIZE, 64).build());
			}
		}
		// Items no other test binds (component binding is global, first come first served).
		// Stand-in for the mod's registered content-id component (registries are frozen in unit tests).
		previous = DynamicContentObjects.CONTENT_ID;
		DynamicContentObjects.CONTENT_ID = DataComponents.ITEM_MODEL;
	}

	@AfterAll
	static void restore() {
		DynamicContentObjects.CONTENT_ID = previous;
	}

	private static ItemStack content(String name, int count) {
		ItemStack stack = new ItemStack(Items.PRISMARINE_SHARD, count);
		stack.set(DynamicContentObjects.CONTENT_ID, Identifier.fromNamespaceAndPath("little_chemistry", name));
		return stack;
	}

	@Test
	void differentInventionsOnOneCarrierAreDifferentItems() {
		ItemStack scoria = content("scoria", 1);
		ItemStack pumice = content("pumice", 1);
		// The carrier comparison generated code used to rely on: true for any two inventions.
		assertTrue(scoria.is(pumice.getItem()));
		assertFalse(DynamicContentObjects.sameItem(scoria, pumice));
		assertFalse(DynamicContentObjects.sameContent(scoria, pumice));
	}

	@Test
	void oneInventionIgnoresCountDamageAndOtherComponentsLikeVanilla() {
		ItemStack framed = content("scoria", 1);
		ItemStack pile = content("scoria", 37);
		pile.set(DataComponents.RARITY, net.minecraft.world.item.Rarity.EPIC);
		pile.set(DataComponents.MAX_DAMAGE, 50);
		pile.set(DataComponents.DAMAGE, 7);
		assertTrue(DynamicContentObjects.sameItem(framed, pile));
		assertTrue(DynamicContentObjects.sameItem(pile, framed));
	}

	@Test
	void vanillaAndBareCarrierStacksKeepTheirItemIdentity() {
		assertTrue(DynamicContentObjects.sameItem(new ItemStack(Items.RABBIT_HIDE), new ItemStack(Items.RABBIT_HIDE, 9)));
		assertFalse(DynamicContentObjects.sameItem(new ItemStack(Items.RABBIT_HIDE), new ItemStack(Items.PRISMARINE_SHARD)));
		assertFalse(DynamicContentObjects.sameItem(new ItemStack(Items.PRISMARINE_SHARD), content("scoria", 1)));
		assertFalse(DynamicContentObjects.sameItem(content("scoria", 1), new ItemStack(Items.PRISMARINE_SHARD)));
		assertTrue(DynamicContentObjects.sameItem(ItemStack.EMPTY, ItemStack.EMPTY));
		assertFalse(DynamicContentObjects.sameItem(ItemStack.EMPTY, content("scoria", 1)));
	}
}
