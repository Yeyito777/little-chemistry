package com.yeyito.littlechemistry.client.realism;

import com.yeyito.littlechemistry.realism.HandTools;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Description lines under an item's name for every vanilla station and hand tool: the lang key
 * {@code description.little_chemistry.<namespace>.<path>} (any item with that key gets one). Generated content
 * carries its own description and is untouched.
 */
public final class ItemDescriptions {
	static final int LINE_LENGTH = 40;

	private ItemDescriptions() {
	}

	public static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			if (stack.isEmpty() || lines.isEmpty()) return;
			List<Component> added = describe(stack);
			if (!added.isEmpty()) lines.addAll(1, added);
		});
	}

	static String key(Identifier id) {
		return "description.little_chemistry." + id.getNamespace() + "." + id.getPath();
	}

	private static List<Component> describe(ItemStack stack) {
		String key = key(BuiltInRegistries.ITEM.getKey(stack.getItem()));
		Language language = Language.getInstance();
		List<Component> added = new ArrayList<>();
		if (language.has(key)) {
			for (String line : wrap(language.getOrDefault(key), LINE_LENGTH)) {
				added.add(Component.literal(line).withStyle(ChatFormatting.GRAY));
			}
		}
		if (stack.is(HandTools.HAND_TOOLS)) {
			added.add(Component.literal("Costs 1 durability when used in crafting").withStyle(ChatFormatting.DARK_GRAY));
		}
		return added;
	}

	/** Greedy word wrap; a word longer than the line stands alone. */
	static List<String> wrap(String text, int width) {
		List<String> lines = new ArrayList<>();
		for (String paragraph : text.split("\n")) {
			StringBuilder line = new StringBuilder();
			for (String word : paragraph.trim().split("\\s+")) {
				if (word.isEmpty()) continue;
				if (!line.isEmpty() && line.length() + 1 + word.length() > width) {
					lines.add(line.toString());
					line.setLength(0);
				}
				if (!line.isEmpty()) line.append(' ');
				line.append(word);
			}
			if (!line.isEmpty()) lines.add(line.toString());
		}
		return lines;
	}
}
