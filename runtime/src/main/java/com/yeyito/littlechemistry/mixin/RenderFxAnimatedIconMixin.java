package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.client.DynamicSpecialItemRenderer;
import com.yeyito.littlechemistry.client.RenderFxClient;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.SpecialModelWrapper;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Generated blocks, armor and spawners draw through a plain special item model, which the GUI caches as a still
 * image. A content whose glow pulses or whose texture animates marks its render state animated so slots redraw it.
 */
@Mixin(SpecialModelWrapper.class)
abstract class RenderFxAnimatedIconMixin {
	@Shadow @Final private SpecialModelRenderer<?> specialRenderer;

	@Inject(method = "update", at = @At("TAIL"))
	private void littleChemistry$animateRenderFx(ItemStackRenderState output, ItemStack stack, ItemModelResolver resolver,
			ItemDisplayContext context, ClientLevel level, ItemOwner owner, int seed, CallbackInfo callback) {
		if (specialRenderer instanceof DynamicSpecialItemRenderer
				&& RenderFxClient.animates(DynamicContentObjects.definition(stack))) {
			output.setAnimated();
		}
	}
}
