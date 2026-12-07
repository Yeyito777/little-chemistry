package com.yeyito.littlechemistry.player.mixin.client;

import com.yeyito.littlechemistry.client.PlayerFormRendering;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Layers form poses on top of vanilla's player animation (body, armor and add-ons all follow). */
@Mixin(PlayerModel.class)
public abstract class PlayerModelFormMixin {
	@Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
	private void littleChemistry$applyFormPose(AvatarRenderState state, CallbackInfo info) {
		PlayerFormRendering.applyPose((PlayerModel) (Object) this, state);
	}
}
