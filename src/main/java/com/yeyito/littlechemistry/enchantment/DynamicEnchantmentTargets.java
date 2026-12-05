package com.yeyito.littlechemistry.enchantment;

import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicHeldType;
import com.yeyito.littlechemistry.content.DynamicTool;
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
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Resolved item targets of a generated enchantment: vanilla item tags and items, plus generated items by content name
 * or category. Generated items share a handful of carrier items, so the vanilla {@code supported_items} holder set cannot
 * name them; {@link #matches} answers for both.
 */
public record DynamicEnchantmentTargets(List<TagKey<Item>> tags, Set<Item> items, Set<String> categories,
		Set<String> contentNames, HolderSet<Item> vanillaSet) {
	/** Generated categories each vanilla enchantable tag implies, so e.g. a generated sword counts as a sword. */
	static final Map<String, List<String>> IMPLIED = Map.ofEntries(
			Map.entry("minecraft:enchantable/sword", List.of("swords")),
			Map.entry("minecraft:enchantable/sweeping", List.of("swords")),
			Map.entry("minecraft:enchantable/sharp_weapon", List.of("swords", "axes")),
			Map.entry("minecraft:enchantable/melee_weapon", List.of("swords", "axes")),
			Map.entry("minecraft:enchantable/weapon", List.of("swords", "axes")),
			Map.entry("minecraft:enchantable/fire_aspect", List.of("swords", "axes")),
			Map.entry("minecraft:enchantable/mining", List.of("pickaxes", "axes", "shovels", "hoes")),
			Map.entry("minecraft:enchantable/mining_loot", List.of("pickaxes", "axes", "shovels", "hoes")),
			Map.entry("minecraft:enchantable/durability", List.of("tools", "armor", "bows", "crossbows")),
			Map.entry("minecraft:enchantable/vanishing", List.of("items")),
			Map.entry("minecraft:enchantable/equippable", List.of("armor")),
			Map.entry("minecraft:enchantable/armor", List.of("armor")),
			Map.entry("minecraft:enchantable/head_armor", List.of("helmets")),
			Map.entry("minecraft:enchantable/chest_armor", List.of("chestplates")),
			Map.entry("minecraft:enchantable/leg_armor", List.of("leggings")),
			Map.entry("minecraft:enchantable/foot_armor", List.of("boots")),
			Map.entry("minecraft:enchantable/bow", List.of("bows")),
			Map.entry("minecraft:enchantable/crossbow", List.of("crossbows")));

	/**
	 * Resolves target strings; problems (unknown tags or items) go to {@code problems}. Generated content names are not
	 * checked here: an item may name one that is deleted later and then simply matches nothing.
	 */
	public static DynamicEnchantmentTargets resolve(List<String> targets, HolderGetter<Item> items,
			Consumer<String> problems) {
		List<TagKey<Item>> tags = new ArrayList<>();
		Set<Item> vanillaItems = new LinkedHashSet<>();
		Set<String> categories = new LinkedHashSet<>();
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
				if (tag) categories.add(id.getPath());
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
				categories.addAll(IMPLIED.getOrDefault(id.toString(), List.of()));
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
		return new DynamicEnchantmentTargets(List.copyOf(tags), Set.copyOf(vanillaItems), Set.copyOf(categories),
				Set.copyOf(contentNames), vanillaSet);
	}

	public boolean matches(ItemStack stack) {
		if (stack.isEmpty()) return false;
		DynamicContentDefinition generated = DynamicContentObjects.CONTENT_ID == null || !stack.has(DynamicContentObjects.CONTENT_ID)
				? null : DynamicContentObjects.definition(stack);
		if (generated != null) {
			// A tome is a book: never itself an enchanting target.
			if (generated.enchantment() != null) return false;
			if (contentNames.contains(generated.name())) return true;
			for (String category : categories) if (inCategory(generated, category)) return true;
		}
		if (items.contains(stack.getItem())) return true;
		for (TagKey<Item> tag : tags) if (stack.is(tag)) return true;
		return false;
	}

	static boolean inCategory(DynamicContentDefinition definition, String category) {
		var item = definition.item();
		var armor = definition.armor();
		DynamicTool tool = item == null ? DynamicTool.NONE : item.tool();
		return switch (category) {
			case "swords" -> tool == DynamicTool.SWORD;
			case "pickaxes" -> tool == DynamicTool.PICKAXE;
			case "axes" -> tool == DynamicTool.AXE;
			case "shovels" -> tool == DynamicTool.SHOVEL;
			case "hoes" -> tool == DynamicTool.HOE;
			case "tools" -> tool != DynamicTool.NONE;
			case "bows" -> item != null && item.heldType() == DynamicHeldType.BOW;
			case "crossbows" -> item != null && item.heldType() == DynamicHeldType.CROSSBOW;
			case "helmets" -> armor != null && armor.slot() == DynamicArmorSlot.HEAD;
			case "chestplates" -> armor != null && armor.slot() == DynamicArmorSlot.CHEST;
			case "leggings" -> armor != null && armor.slot() == DynamicArmorSlot.LEGGINGS;
			case "boots" -> armor != null && armor.slot() == DynamicArmorSlot.BOOTS;
			case "armor" -> armor != null;
			case "items" -> true;
			default -> false;
		};
	}
}
