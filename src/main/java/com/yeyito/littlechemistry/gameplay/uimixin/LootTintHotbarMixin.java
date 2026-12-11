package com.yeyito.littlechemistry.gameplay.uimixin;

import com.yeyito.littlechemistry.client.ui.LootTint;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Loot Tint in the hotbar and offhand slots. */
@Mixin(Hud.class)
public abstract class LootTintHotbarMixin {
	@Inject(method = "extractSlot", at = @At("HEAD"))
	private void littleChemistry$lootTint(GuiGraphicsExtractor graphics, int x, int y, DeltaTracker deltaTracker,
			Player player, ItemStack stack, int seed, CallbackInfo ci) {
		LootTint.slot(graphics, x, y, stack);
	}
}
