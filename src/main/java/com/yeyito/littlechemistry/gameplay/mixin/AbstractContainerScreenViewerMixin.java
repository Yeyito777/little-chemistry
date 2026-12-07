package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.client.viewer.RecipeViewerClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Draws the recipe viewer's ingredient list beside every container screen. Every container screen (including
 * recipe-book screens, which override the render method) draws its carried stack last, so the list goes there.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenViewerMixin {
	@Inject(method = "extractCarriedItem", at = @At("HEAD"))
	private void littleChemistry$renderIngredientList(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
			CallbackInfo callback) {
		RecipeViewerClient.renderContainerOverlay((AbstractContainerScreen<?>) (Object) this, graphics,
				mouseX, mouseY, 0.0F);
	}
}
