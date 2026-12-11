package com.yeyito.littlechemistry.gameplay.uimixin;

import com.yeyito.littlechemistry.client.ui.LootTint;
import com.yeyito.littlechemistry.content.DynamicRarity;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTextTooltip;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Loot Tint: a tooltip whose second lines carry the rarity marker gets the tier's frame and a rule under that line. */
@Mixin(GuiGraphicsExtractor.class)
public abstract class LootTintTooltipMixin {
	@ModifyVariable(method = "setTooltipForNextFrameInternal(Lnet/minecraft/client/gui/Font;Ljava/util/List;IILnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;Lnet/minecraft/resources/Identifier;ZZ)V",
			at = @At("HEAD"), argsOnly = true)
	private @Nullable Identifier littleChemistry$lootTint(@Nullable Identifier style, Font font,
			List<ClientTooltipComponent> lines, int xo, int yo, ClientTooltipPositioner positioner) {
		int limit = Math.min(lines.size(), 4);
		for (int index = 1; index < limit; index++) {
			if (!(lines.get(index) instanceof ClientTextTooltip text)) continue;
			DynamicRarity rarity = littleChemistry$marker((ClientTextTooltipAccessor) text);
			if (rarity == null) continue;
			if (index + 1 >= lines.size() || !(lines.get(index + 1) instanceof LootTint.Rule)) {
				try {
					lines.add(index + 1, new LootTint.Rule(rarity.rgb()));
				} catch (UnsupportedOperationException immutable) {
					// leave the lines as they are
				}
			}
			return style != null ? style : LootTint.tooltipStyle(rarity);
		}
		return style;
	}

	@Unique
	private static @Nullable DynamicRarity littleChemistry$marker(ClientTextTooltipAccessor text) {
		DynamicRarity[] found = new DynamicRarity[1];
		text.littleChemistry$text().accept((index, style, codePoint) -> {
			found[0] = LootTint.fromMarker(style.getInsertion());
			return false;
		});
		return found[0];
	}
}
