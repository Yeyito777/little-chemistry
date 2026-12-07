package com.yeyito.littlechemistry.effect.mixin;

import com.yeyito.littlechemistry.client.DynamicEffectIcons;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A rebuilt GUI atlas starts from the blank effect-icon images, so invented effect icons are written again. */
@Mixin(TextureAtlas.class)
public abstract class GuiAtlasEffectIconsMixin {
	@Inject(method = "upload", at = @At("TAIL"))
	private void littleChemistry$rewriteEffectIcons(SpriteLoader.Preparations preparations, CallbackInfo callback) {
		if (((TextureAtlas) (Object) this).location().equals(Sheets.GUI_SHEET)) DynamicEffectIcons.atlasReloaded();
	}
}
