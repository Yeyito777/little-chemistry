package com.yeyito.littlechemistry.ai.generation;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemIdentityLintTest {
	@Test
	void warnsOnCarrierOnlyStackComparisons() {
		String source = """
				final class GeneratedBehaviorImpl {
				    void a(ItemStack held, ItemStack stack) {
				        if (held.isEmpty() || held.getItem() != stack.getItem()) return;
				    }
				    boolean b(Player player, ItemStack stack) {
				        return player.getMainHandItem().getItem() == stack.getItem();
				    }
				    boolean c(ItemStack result, ItemStack material) {
				        return result.is(material.getItem());
				    }
				    boolean d(ItemStack a, ItemStack b) {
				        return a.getItem().equals(b.getItem());
				    }
				}
				""";
		List<String> warnings = ItemIdentityLint.warnings(source);
		assertEquals(4, warnings.size(), warnings.toString());
		assertTrue(warnings.get(0).startsWith("Line 3: `held.getItem() != stack.getItem()`"), warnings.get(0));
		assertTrue(warnings.get(1).startsWith("Line 6: `player.getMainHandItem().getItem() == stack.getItem()`"));
		assertTrue(warnings.get(2).startsWith("Line 9: `result.is(material.getItem())`"));
		assertTrue(warnings.get(3).startsWith("Line 12:"));
		assertTrue(warnings.get(0).contains("DynamicContentObjects.sameItem(a, b)"));
	}

	@Test
	void ignoresCorrectComparisonsCommentsStringsAndLiveIs() {
		String source = """
				final class GeneratedBehaviorImpl {
				    // held.getItem() == stack.getItem() was wrong
				    /* a.is(b.getItem()) */
				    String s = "x.getItem() == y.getItem()";
				    boolean a(ItemStack filter, ItemStack stack, Live live, ItemEntity item) {
				        return ItemStack.isSameItem(filter, stack) || DynamicContentObjects.sameItem(filter, stack)
				                || stack.is(Items.STONE) || stack.getItem() == Items.STONE || live.is(item.getItem());
				    }
				}
				""";
		assertEquals(List.of(), ItemIdentityLint.warnings(source));
	}
}
