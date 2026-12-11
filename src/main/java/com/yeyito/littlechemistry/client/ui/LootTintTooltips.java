package com.yeyito.littlechemistry.client.ui;

import com.yeyito.littlechemistry.content.DynamicRarity;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

/**
 * Tooltip text for Loot Tint: the name in the tier colour and a "&lt;Tier&gt; Item" line under it. The line carries an
 * insertion marker so the tooltip renderer can give every item tooltip (containers, the recipe viewer, any screen)
 * the tier's frame and rule without knowing which stack it came from.
 */
public final class LootTintTooltips {
	private static final Identifier LATE = Identifier.fromNamespaceAndPath("little_chemistry", "loot_tint");

	private LootTintTooltips() {
	}

	public static void register() {
		ItemTooltipCallback.EVENT.addPhaseOrdering(Event.DEFAULT_PHASE, LATE);
		ItemTooltipCallback.EVENT.register(LATE, (stack, context, flag, lines) -> {
			if (lines.isEmpty() || stack.isEmpty()) return;
			DynamicRarity rarity = LootTint.tier(stack);
			if (rarity == DynamicRarity.COMMON) return;
			lines.set(0, lines.get(0).copy().withColor(rarity.rgb()));
			lines.add(1, line(rarity));
		});
	}

	static Component line(DynamicRarity rarity) {
		return Component.literal(rarity.label() + " Item").withStyle(Style.EMPTY
				.withColor(LootTint.scale(rarity.rgb(), 0.62f))
				.withInsertion(LootTint.MARKER + rarity.serializedName()));
	}
}
