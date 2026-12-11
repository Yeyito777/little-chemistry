package com.yeyito.littlechemistry.modifier.mixin.client;

import com.yeyito.littlechemistry.modifier.client.ModifierClient;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The modifier outline: a modified mob in range glows in its first modifier's colour (host option). */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererModifierOutlineMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void littleChemistry$modifierOutline(Entity entity, EntityRenderState state, float partialTicks,
			CallbackInfo callback) {
		if (state.outlineColor == 0) {
			int color = ModifierClient.outline(entity);
			if (color != 0) state.outlineColor = color;
		}
	}
}
