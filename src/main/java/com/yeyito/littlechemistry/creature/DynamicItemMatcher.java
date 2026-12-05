package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.ValidationProblems;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * One item key of a list: a registered item id ({@code minecraft:bone}), an item tag ({@code #minecraft:logs}), or
 * generated content ({@code little_chemistry:<name>}, matching that invention's stacks).
 */
public record DynamicItemMatcher(Identifier id, boolean tag) {
	public DynamicItemMatcher {
		if (id == null) throw new IllegalArgumentException("Item key is required");
	}

	public static DynamicItemMatcher parse(String key) {
		if (key == null || key.isBlank()) {
			ValidationProblems.report("Item keys must be an item id, #tag, or little_chemistry:<name>");
			return new DynamicItemMatcher(Identifier.withDefaultNamespace("air"), false);
		}
		String value = key.strip();
		boolean tag = value.startsWith("#");
		Identifier id = Identifier.tryParse(tag ? value.substring(1) : value);
		if (id == null) {
			ValidationProblems.report("Invalid item key '" + key + "' (use minecraft:bone, #minecraft:logs, or "
					+ "little_chemistry:<name>)");
			return new DynamicItemMatcher(Identifier.withDefaultNamespace("air"), false);
		}
		return new DynamicItemMatcher(id, tag);
	}

	public static List<DynamicItemMatcher> parseAll(List<String> keys, String what, int max) {
		List<DynamicItemMatcher> parsed = new ArrayList<>();
		if (keys != null) for (String key : keys) parsed.add(parse(key));
		if (parsed.size() > max) ValidationProblems.report(what + " accepts at most " + max + " item keys");
		return List.copyOf(parsed);
	}

	/** Generated content key ({@code little_chemistry:<name>}). */
	public boolean generated() {
		return !tag && LittleChemistry.MOD_ID.equals(id.getNamespace());
	}

	public boolean matches(ItemStack stack) {
		if (stack == null || stack.isEmpty()) return false;
		DynamicContentDefinition content = DynamicContentObjects.definition(stack);
		if (generated()) return content != null && content.name().equals(id.getPath());
		if (content != null) return false;
		if (tag) return stack.is(TagKey.create(Registries.ITEM, id));
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
	}

	public static boolean any(List<DynamicItemMatcher> matchers, ItemStack stack) {
		for (DynamicItemMatcher matcher : matchers) if (matcher.matches(stack)) return true;
		return false;
	}

	/** Problem text when this key names nothing on the running server, else null. */
	public String problem(String ownName) {
		if (generated()) {
			return id.getPath().equals(ownName)
					|| com.yeyito.littlechemistry.content.DynamicContentCatalog.find(id.getPath()) != null ? null
					: "Unknown generated item " + id + " (use little_chemistry:<name> of existing generated content)";
		}
		if (tag) {
			return BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, id)).isPresent() ? null
					: "Unknown item tag #" + id;
		}
		Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(null);
		if (item == null || item == net.minecraft.world.item.Items.AIR) return "Unknown item " + id;
		return DynamicContentObjects.isCarrierItem(item) ? "Use little_chemistry:<name> instead of carrier item " + id
				: null;
	}

	@Override
	public String toString() {
		return (tag ? "#" : "") + id;
	}
}
