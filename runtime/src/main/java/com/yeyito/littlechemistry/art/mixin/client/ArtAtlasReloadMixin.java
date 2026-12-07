package com.yeyito.littlechemistry.art.mixin.client;

import com.yeyito.littlechemistry.art.client.ArtClient;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A rebuilt banner or shield atlas starts from the blank pattern images, so invented patterns are written again. */
@Mixin(TextureAtlas.class)
public abstract class ArtAtlasReloadMixin {
	@Inject(method = "upload", at = @At("TAIL"))
	private void littleChemistry$rewriteInventedPatterns(SpriteLoader.Preparations preparations, CallbackInfo callback) {
		ArtClient.atlasReloaded(((TextureAtlas) (Object) this).location());
	}
}
