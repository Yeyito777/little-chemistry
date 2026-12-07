package com.yeyito.littlechemistry.crafting;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecipeIngredientIdentityTest {
	private static net.minecraft.core.component.DataComponentType<Identifier> previous;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (var item : List.of(Items.PAPER, Items.STICK)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
						.set(DataComponents.MAX_STACK_SIZE, 64).build());
			}
		}
		// Stand-in for the mod's registered content-id component (registries are frozen in unit tests).
		previous = DynamicContentObjects.CONTENT_ID;
		DynamicContentObjects.CONTENT_ID = DataComponents.ITEM_MODEL;
	}

	@AfterAll
	static void restore() {
		DynamicContentObjects.CONTENT_ID = previous;
	}

	private static ItemStack content(String name) {
		ItemStack stack = new ItemStack(Items.PAPER);
		stack.set(DynamicContentObjects.CONTENT_ID, Identifier.fromNamespaceAndPath("little_chemistry", name));
		return stack;
	}

	@Test
	void inventedItemsMatchByContentEvenWithRuntimeComponents() {
		ItemStack recorded = content("iron_ring");
		ItemStack worn = content("iron_ring");
		CompoundTag tag = new CompoundTag();
		tag.putInt("charge", 3);
		worn.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		assertTrue(RecipeIngredient.same(recorded, worn));
		assertEquals(RecipeIngredient.hash(recorded), RecipeIngredient.hash(worn));
		assertFalse(RecipeIngredient.same(recorded, content("copper_ring")));
		RecipeSignature first = new RecipeSignature(1, 2, List.of(recorded, new ItemStack(Items.STICK)), "a".repeat(64));
		RecipeSignature second = new RecipeSignature(1, 2, List.of(worn, new ItemStack(Items.STICK)), "a".repeat(64));
		assertEquals(first, second);
		assertEquals(first.hashCode(), second.hashCode());
	}

	@Test
	void vanillaItemsStillMatchExactly() {
		ItemStack plain = new ItemStack(Items.STICK);
		ItemStack tagged = new ItemStack(Items.STICK);
		CompoundTag tag = new CompoundTag();
		tag.putInt("x", 1);
		tagged.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		assertFalse(RecipeIngredient.same(plain, tagged));
		assertFalse(RecipeIngredient.same(plain, content("stick_like")));
	}
}
