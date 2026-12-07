package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.client.DynamicFluidTextures;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A rebuilt block atlas starts from the blank fluid-slot images, so generated fluid artwork is written again. */
@Mixin(TextureAtlas.class)
public abstract class TextureAtlasReloadMixin {
	@Inject(method = "upload", at = @At("TAIL"))
	private void littleChemistry$rewriteFluidSlots(SpriteLoader.Preparations preparations, CallbackInfo callback) {
		if (((TextureAtlas) (Object) this).location().equals(TextureAtlas.LOCATION_BLOCKS)) {
			DynamicFluidTextures.atlasReloaded();
			com.yeyito.littlechemistry.client.NaturalBlockTextures.atlasReloaded();
		}
	}
}
