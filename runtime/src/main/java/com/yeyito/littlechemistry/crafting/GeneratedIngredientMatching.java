package com.yeyito.littlechemistry.crafting;

import com.yeyito.littlechemistry.content.DynamicCarrierBlockItem;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicItemCarrier;
import com.yeyito.littlechemistry.content.DynamicItemTags;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Vanilla recipes may take generated stacks through tags (a generated plank where {@code #minecraft:planks} is wanted).
 * {@code Ingredient.test} already asks the stack ({@code ItemStack.is(HolderSet)} answers per-definition tags), but two
 * vanilla paths only see the shared carrier item: shapeless matching counts items by holder, and recipe property sets
 * (furnace/smithing/brewing slot routing) hold item holders. These fill those gaps; vanilla stacks never reach them.
 */
public final class GeneratedIngredientMatching {
	private GeneratedIngredientMatching() {
	}

	public static boolean isCarrier(ItemStack stack) {
		Item item = stack.getItem();
		return item instanceof DynamicItemCarrier || item instanceof DynamicCarrierBlockItem;
	}

	/** True when any non-empty stack is a generated carrier, i.e. holder-based counting may miss a tag match. */
	public static boolean hasCarrier(List<ItemStack> stacks) {
		for (ItemStack stack : stacks) {
			if (!stack.isEmpty() && isCarrier(stack)) return true;
		}
		return false;
	}

	/**
	 * Shapeless matching by stack: every ingredient takes a distinct non-empty stack it accepts, and every stack is
	 * used (bipartite matching; at most a grid's worth of each).
	 */
	public static <I extends Predicate<ItemStack>> boolean matchesShapeless(List<I> ingredients, List<ItemStack> slots) {
		ItemStack[] stacks = slots.stream().filter(stack -> !stack.isEmpty()).toArray(ItemStack[]::new);
		int size = ingredients.size();
		if (stacks.length != size) return false;
		boolean[][] accepts = new boolean[size][size];
		for (int ingredient = 0; ingredient < size; ingredient++) {
			boolean any = false;
			for (int stack = 0; stack < size; stack++) {
				accepts[ingredient][stack] = ingredients.get(ingredient).test(stacks[stack]);
				any |= accepts[ingredient][stack];
			}
			if (!any) return false;
		}
		int[] owner = new int[size];
		Arrays.fill(owner, -1);
		for (int ingredient = 0; ingredient < size; ingredient++) {
			if (!augment(ingredient, accepts, owner, new boolean[size])) return false;
		}
		return true;
	}

	private static boolean augment(int ingredient, boolean[][] accepts, int[] owner, boolean[] seen) {
		for (int stack = 0; stack < owner.length; stack++) {
			if (!accepts[ingredient][stack] || seen[stack]) continue;
			seen[stack] = true;
			if (owner[stack] < 0 || augment(owner[stack], accepts, owner, seen)) {
				owner[stack] = ingredient;
				return true;
			}
		}
		return false;
	}

	/**
	 * Recipe property sets keep only the items their ingredients expanded to, so a generated stack counts when one of
	 * its declared {@code little_chemistry:item_tags} contains such an item. Same answer on server and client.
	 */
	public static boolean inPropertySet(Set<Holder<Item>> items, ItemStack stack) {
		if (items.isEmpty() || DynamicContentObjects.ITEM_TAGS == null || !isCarrier(stack)) return false;
		DynamicItemTags declared = stack.get(DynamicContentObjects.ITEM_TAGS);
		if (declared == null) return false;
		for (TagKey<Item> tag : declared.tags()) {
			var members = BuiltInRegistries.ITEM.get(tag);
			if (members.isEmpty()) continue;
			for (Holder<Item> member : members.get()) {
				if (items.contains(member)) return true;
			}
		}
		return false;
	}
}
