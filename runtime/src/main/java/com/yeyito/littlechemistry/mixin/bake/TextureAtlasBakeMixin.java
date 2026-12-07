package com.yeyito.littlechemistry.mixin.bake;

import com.yeyito.littlechemistry.client.BakedBlockAtlas;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A (re)stitched block atlas has blank baked-block pages at new places: find them before sections re-mesh. */
@Mixin(TextureAtlas.class)
public abstract class TextureAtlasBakeMixin {
	@Inject(method = "upload", at = @At("TAIL"))
	private void littleChemistry$findBakedPages(SpriteLoader.Preparations preparations, CallbackInfo callback) {
		TextureAtlas atlas = (TextureAtlas) (Object) this;
		if (atlas.location().equals(TextureAtlas.LOCATION_BLOCKS)) BakedBlockAtlas.atlasReloaded(atlas);
	}
}
