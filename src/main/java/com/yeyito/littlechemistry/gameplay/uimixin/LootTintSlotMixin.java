package com.yeyito.littlechemistry.gameplay.uimixin;

import com.yeyito.littlechemistry.client.ui.LootTint;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Loot Tint: every container slot holding an uncommon-or-better item fills from below in the tier colour. */
@Mixin(AbstractContainerScreen.class)
public abstract class LootTintSlotMixin {
	@Inject(method = "extractSlot", at = @At("HEAD"))
	private void littleChemistry$lootTint(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
		if (slot.hasItem()) LootTint.slot(graphics, slot.x, slot.y, slot.getItem());
	}
}
