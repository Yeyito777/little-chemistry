package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yeyito.littlechemistry.client.hud.OverlayMessageWrap;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Wraps an action-bar message too wide for the screen onto several lines, growing upward from vanilla's line. */
@Mixin(Hud.class)
public abstract class OverlayMessageWrapMixin {
	@WrapOperation(method = "extractOverlayMessage", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/"
			+ "GuiGraphicsExtractor;textWithBackdrop(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;"
			+ "IIII)V"))
	private void littleChemistry$wrapOverlay(GuiGraphicsExtractor graphics, Font font, Component message, int x, int y,
			int width, int color, Operation<Void> original) {
		if (!OverlayMessageWrap.draw(graphics, font, message, width, y, color)) {
			original.call(graphics, font, message, x, y, width, color);
		}
	}
}
