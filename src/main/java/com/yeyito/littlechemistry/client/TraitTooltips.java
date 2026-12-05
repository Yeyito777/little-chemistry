package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.trait.DynamicTraitSet;
import com.yeyito.littlechemistry.trait.DynamicTraits;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.Map;

/**
 * One tooltip line listing a stack's traits: always for inventions and stacks given traits at runtime, and for vanilla
 * items' default traits only with advanced tooltips (F3+H).
 */
public final class TraitTooltips {
	private TraitTooltips() {
	}

	public static void register() {
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			if (stack.isEmpty() || DynamicTraits.COMPONENT == null) return;
			boolean invention = DynamicContentObjects.definition(stack) != null;
			if (!invention && !stack.has(DynamicTraits.COMPONENT) && !flag.isAdvanced()) return;
			DynamicTraitSet traits = DynamicTraits.of(stack);
			if (traits.values().isEmpty()) return;
			lines.add(Math.min(lines.size(), 1), line(traits));
		});
	}

	static Component line(DynamicTraitSet traits) {
		StringBuilder text = new StringBuilder();
		for (Map.Entry<String, String> entry : traits.values().entrySet()) {
			if (!text.isEmpty()) text.append(", ");
			String name = entry.getKey().replace('_', ' ');
			text.append(Character.toUpperCase(name.charAt(0))).append(name.substring(1));
			if (!entry.getValue().isEmpty()) text.append(' ').append(entry.getValue());
		}
		return Component.literal(text.toString()).withStyle(ChatFormatting.DARK_AQUA);
	}
}
