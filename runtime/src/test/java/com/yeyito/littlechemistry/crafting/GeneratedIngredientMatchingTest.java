package com.yeyito.littlechemistry.crafting;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GeneratedIngredientMatchingTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		for (Item item : List.of(Items.STICK, Items.OAK_PLANKS, Items.STRING, Items.BUCKET)) {
			if (!item.builtInRegistryHolder().areComponentsBound()) {
				item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
						.set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, item == Items.BUCKET ? 16 : 64)
						.build());
			}
		}
		if (DynamicContentObjects.CRAFT_REMAINDER == null) {
			DynamicContentObjects.CRAFT_REMAINDER = DataComponentType.<ItemStackTemplate>builder()
					.persistent(ItemStackTemplate.CODEC).build();
		}
	}

	private static Predicate<ItemStack> any(Item... items) {
		return stack -> {
			for (Item item : items) if (stack.is(item)) return true;
			return false;
		};
	}

	@Test
	void shapelessMatchingPairsEveryIngredientWithADistinctStack() {
		// A flexible ingredient listed first must not steal the only stack the strict one accepts.
		List<Predicate<ItemStack>> ingredients = List.of(any(Items.OAK_PLANKS, Items.STICK), any(Items.STICK));
		List<ItemStack> grid = List.of(new ItemStack(Items.STICK), ItemStack.EMPTY, new ItemStack(Items.OAK_PLANKS));
		assertTrue(GeneratedIngredientMatching.matchesShapeless(ingredients, grid));

		assertFalse(GeneratedIngredientMatching.matchesShapeless(ingredients,
				List.of(new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.OAK_PLANKS))));
		assertFalse(GeneratedIngredientMatching.matchesShapeless(ingredients, List.of(new ItemStack(Items.STICK))));
		assertFalse(GeneratedIngredientMatching.matchesShapeless(ingredients, List.of(new ItemStack(Items.STICK),
				new ItemStack(Items.OAK_PLANKS), new ItemStack(Items.STICK))));
	}

	@Test
	void vanillaStacksAreNotCarriers() {
		assertFalse(GeneratedIngredientMatching.hasCarrier(List.of(new ItemStack(Items.STICK), ItemStack.EMPTY)));
	}

	@Test
	void consumedIngredientsLeaveTheirRemainderInTheEmptiedSlotOrAsLeftovers() {
		ItemStack fuel = new ItemStack(Items.STRING, 3);
		fuel.set(DynamicContentObjects.CRAFT_REMAINDER, new ItemStackTemplate(Items.BUCKET));
		List<ItemStack> slots = new ArrayList<>(List.of(fuel));
		List<ItemStack> leftovers = new ArrayList<>();

		IngredientRemainders.consume(slots, 0, 1, 64, leftovers);
		assertEquals(2, slots.getFirst().getCount());
		assertEquals(1, leftovers.size());
		assertEquals(Items.BUCKET, leftovers.getFirst().getItem());

		leftovers.clear();
		IngredientRemainders.consume(slots, 0, 2, 64, leftovers);
		assertEquals(Items.BUCKET, slots.getFirst().getItem());
		assertEquals(2, slots.getFirst().getCount());
		assertTrue(leftovers.isEmpty());

		List<ItemStack> plain = new ArrayList<>(List.of(new ItemStack(Items.STRING, 2)));
		IngredientRemainders.consume(plain, 0, 2, 64, leftovers);
		assertTrue(plain.getFirst().isEmpty());
		assertTrue(leftovers.isEmpty());
	}
}
