package com.yeyito.littlechemistry.enchantment;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Resolved item targets of a generated enchantment: vanilla item tags and items, plus generated items by content name.
 * Generated items share a handful of carrier items but answer tag checks from their own definition
 * ({@code DynamicItemTags}), so {@link #matches} asks the stack for each tag rather than the vanilla holder set.
 */
public record DynamicEnchantmentTargets(List<TagKey<Item>> tags, Set<Item> items, Set<String> contentNames,
		HolderSet<Item> vanillaSet) {
	/**
	 * Resolves target strings; problems (unknown tags or items) go to {@code problems}. Generated content names are not
	 * checked here: an item may name one that is deleted later and then simply matches nothing.
	 */
	public static DynamicEnchantmentTargets resolve(List<String> targets, HolderGetter<Item> items,
			Consumer<String> problems) {
		List<TagKey<Item>> tags = new ArrayList<>();
		Set<Item> vanillaItems = new LinkedHashSet<>();
		Set<String> contentNames = new LinkedHashSet<>();
		List<HolderSet<Item>> sets = new ArrayList<>();
		List<Holder<Item>> direct = new ArrayList<>();
		for (String target : targets) {
			boolean tag = target.startsWith("#");
			Identifier id = Identifier.tryParse(tag ? target.substring(1) : target);
			if (id == null) {
				problems.accept("Item target '" + target + "' is not a valid id");
				continue;
			}
			if (id.getNamespace().equals("little_chemistry")) {
				if (tag) problems.accept("Item target " + target + " is not a tag; use vanilla tags");
				else contentNames.add(id.getPath());
				continue;
			}
			if (tag) {
				TagKey<Item> key = TagKey.create(Registries.ITEM, id);
				var named = items.get(key);
				if (named.isEmpty()) {
					problems.accept("Unknown item tag #" + id + " (see reference/vanilla or data/minecraft/tags/item)");
					continue;
				}
				tags.add(key);
				sets.add(named.get());
			} else {
				var holder = items.get(ResourceKey.create(Registries.ITEM, id));
				if (holder.isEmpty()) {
					problems.accept("Unknown item " + id);
					continue;
				}
				vanillaItems.add(holder.get().value());
				direct.add(holder.get());
			}
		}
		HolderSet<Item> vanillaSet;
		if (sets.size() == 1 && direct.isEmpty()) vanillaSet = sets.getFirst();
		else {
			Set<Holder<Item>> union = new LinkedHashSet<>(direct);
			for (HolderSet<Item> set : sets) for (Holder<Item> holder : set) union.add(holder);
			vanillaSet = HolderSet.direct(List.copyOf(union));
		}
		return new DynamicEnchantmentTargets(List.copyOf(tags), Set.copyOf(vanillaItems), Set.copyOf(contentNames),
				vanillaSet);
	}

	public boolean matches(ItemStack stack) {
		if (stack.isEmpty()) return false;
		DynamicContentDefinition generated = DynamicContentObjects.CONTENT_ID == null || !stack.has(DynamicContentObjects.CONTENT_ID)
				? null : DynamicContentObjects.definition(stack);
		if (generated != null) {
			// A tome is a book: never itself an enchanting target.
			if (generated.enchantment() != null) return false;
			if (contentNames.contains(generated.name())) return true;
		}
		if (items.contains(stack.getItem())) return true;
		// stack.is(tag) also answers a generated stack's own tags (ItemStackTagsMixin / DynamicItemTags).
		for (TagKey<Item> tag : tags) if (stack.is(tag)) return true;
		return false;
	}
}
