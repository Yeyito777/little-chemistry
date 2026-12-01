package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.client.viewer.RecipeViewerClient;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the recipe viewer's ingredient list beside every container screen, beneath the carried stack. */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenViewerMixin {
	@Inject(method = "extractRenderState", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;extractCarriedItem(Lnet/minecraft/client/gui/GuiGraphicsExtractor;II)V"))
	private void littleChemistry$renderIngredientList(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
			float partialTick, CallbackInfo callback) {
		RecipeViewerClient.renderContainerOverlay((AbstractContainerScreen<?>) (Object) this, graphics,
				mouseX, mouseY, partialTick);
	}
}
