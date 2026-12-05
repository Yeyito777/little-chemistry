package com.yeyito.littlechemistry.art.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yeyito.littlechemistry.art.DynamicArt;
import com.yeyito.littlechemistry.art.client.ArtClient;
import com.yeyito.littlechemistry.art.client.PaintingArtRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.PaintingRenderer;
import net.minecraft.client.renderer.entity.state.PaintingRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Invented painting carriers draw their front from the invention's own texture at its exact resolution. */
@Mixin(PaintingRenderer.class)
public abstract class PaintingArtRendererMixin {
	@WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/PaintingRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/PaintingRenderer;renderPainting(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/rendertype/RenderType;[IIILnet/minecraft/client/renderer/texture/TextureAtlasSprite;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;)V"))
	private void littleChemistry$inventedPainting(PaintingRenderer renderer, PoseStack poseStack, SubmitNodeCollector nodes,
			RenderType renderType, int[] light, int width, int height, TextureAtlasSprite front, TextureAtlasSprite back,
			Operation<Void> original, @Local(argsOnly = true) PaintingRenderState state) {
		int slot = state.variant == null ? -1 : DynamicArt.paintingSlot(state.variant.assetId());
		if (slot < 0) {
			original.call(renderer, poseStack, nodes, renderType, light, width, height, front, back);
			return;
		}
		PaintingArtRenderer.render(poseStack, nodes, renderType, light, width, height, back, ArtClient.paintingTexture(slot));
	}
}
