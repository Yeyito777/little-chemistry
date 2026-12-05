package com.yeyito.littlechemistry.player.mixin.client;

import com.yeyito.littlechemistry.client.PlayerFormRendering;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Captures each player's active forms into the render state once per frame. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererFormMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
			at = @At("TAIL"))
	private void littleChemistry$extractForms(Avatar avatar, AvatarRenderState state, float partialTicks, CallbackInfo info) {
		PlayerFormRendering.extract(avatar, state, partialTicks);
	}
}
