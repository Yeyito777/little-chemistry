package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.client.space.SpaceEnding;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws the ending's title and credits, which show even while the rest of the HUD is hidden for it. */
@Mixin(Hud.class)
public abstract class SpaceHudMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void littleChemistry$ending(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker, CallbackInfo callback) {
		SpaceEnding.draw(graphics);
	}
}
