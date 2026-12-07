package com.yeyito.littlechemistry.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yeyito.littlechemistry.client.DynamicArmorModels;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.EquipmentAsset;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Substitutes authored geometry for dynamic armor that opts into it, and Minecraft's armor model with floating caps
 * hidden for an LC sheet that needs it; any other armor keeps the vanilla model untouched.
 */
@Mixin(HumanoidArmorLayer.class)
abstract class HumanoidArmorLayerMixin {
	@Redirect(method = "renderArmorPiece", at = @At(value = "INVOKE", target =
			"Lnet/minecraft/client/renderer/entity/layers/EquipmentLayerRenderer;renderLayers("
					+ "Lnet/minecraft/client/resources/model/EquipmentClientInfo$LayerType;"
					+ "Lnet/minecraft/resources/ResourceKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;"
					+ "Lnet/minecraft/world/item/ItemStack;Lcom/mojang/blaze3d/vertex/PoseStack;"
					+ "Lnet/minecraft/client/renderer/SubmitNodeCollector;II)V"))
	private <S> void littleChemistry$useAuthoredArmorGeometry(EquipmentLayerRenderer renderer,
			EquipmentClientInfo.LayerType layerType, ResourceKey<EquipmentAsset> asset,
			Model<? super S> vanillaModel, S state, ItemStack stack, PoseStack poseStack,
			SubmitNodeCollector nodes, int light, int outlineColor) {
		// A sheet state selected by the stack's held state (visor up, runes lit) swaps the worn sheet.
		var activeSheet = DynamicArmorModels.activeSheet(stack);
		if (activeSheet != null) asset = com.yeyito.littlechemistry.content.DynamicContentObjects.armorAsset(activeSheet.hash());
		if (state instanceof HumanoidRenderState humanoidState && !humanoidState.isBaby
				&& vanillaModel instanceof HumanoidModel<?> selectedModel) {
			var authored = DynamicArmorModels.find(stack, selectedModel);
			String sheetHash = activeSheet != null ? activeSheet.hash() : DynamicArmorModels.sheetHash(stack);
			if (sheetHash != null && DynamicArmorModels.skinHash(stack) == null
					&& com.yeyito.littlechemistry.client.DynamicTranslucency.isTranslucentArmor(sheetHash)) {
				// Glass visors, gauze, ghostly mail: a sheet with partial alpha needs a blended pipeline, which the
				// equipment renderer (cutout only) cannot choose. Dye layers and trims do not apply to such a sheet.
				@SuppressWarnings("unchecked") Model<? super S> model = authored != null
						? (Model<? super S>) authored : vanillaModel;
				var texture = com.yeyito.littlechemistry.client.DynamicArmorAssets.textureLocation(sheetHash, layerType);
				var renderType = stack.hasFoil()
						? net.minecraft.client.renderer.rendertype.RenderTypes.itemTranslucentGlintSpecial(texture)
						: net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucent(texture);
				nodes.order(1).submitModel(model, state, poseStack, renderType, light,
						net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, -1, null, outlineColor);
				return;
			}
			if (authored != null) {
				@SuppressWarnings("unchecked") Model<? super S> replacement = (Model<? super S>) authored;
				// Vanilla trim UVs describe the fixed armor shell and have no meaningful mapping onto arbitrary authored
				// cuboid nets. Preserve every other component and native render behavior, but omit that incompatible overlay.
				ItemStack renderedStack = stack;
				if (stack.has(DataComponents.TRIM) && DynamicArmorModels.hasAuthoredGeometry(stack)) {
					renderedStack = stack.copy();
					renderedStack.remove(DataComponents.TRIM);
				}
				String skinHash = DynamicArmorModels.skinHash(stack);
				if (skinHash != null) {
					// A rig with its own skin bypasses the equipment asset's 64x32 sheet; dye and trims do not apply.
					if (!com.yeyito.littlechemistry.client.RuntimeTextureStore.areTexturesReady(java.util.Set.of(skinHash))) return;
					var texture = com.yeyito.littlechemistry.client.RuntimeTextureStore.texture(skinHash);
					boolean translucent = com.yeyito.littlechemistry.client.DynamicTranslucency.isTranslucent(skinHash);
					var renderType = translucent ? net.minecraft.client.renderer.rendertype.RenderTypes.entityTranslucent(texture)
							: stack.hasFoil() ? net.minecraft.client.renderer.rendertype.RenderTypes.armorCutoutNoCullGlint(texture)
							: net.minecraft.client.renderer.rendertype.RenderTypes.armorCutoutNoCull(texture);
					nodes.order(1).submitModel(replacement, state, poseStack, renderType, light,
							net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY, -1, null, outlineColor);
					com.yeyito.littlechemistry.client.RenderFxDraw.armor(replacement, state, stack, poseStack, nodes, outlineColor);
					return;
				}
				renderer.renderLayers(layerType, asset, replacement, state, renderedStack,
						poseStack, nodes, light, outlineColor);
				com.yeyito.littlechemistry.client.RenderFxDraw.armor(replacement, state, stack, poseStack, nodes, outlineColor);
				return;
			}
		}
		renderer.renderLayers(layerType, asset, vanillaModel, state, stack, poseStack, nodes, light, outlineColor);
		if (!(state instanceof HumanoidRenderState humanoid) || !humanoid.isBaby) {
			com.yeyito.littlechemistry.client.RenderFxDraw.armor(vanillaModel, state, stack, poseStack, nodes, outlineColor);
		}
	}
}
