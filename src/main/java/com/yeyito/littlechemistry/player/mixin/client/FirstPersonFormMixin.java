package com.yeyito.littlechemistry.player.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import com.yeyito.littlechemistry.client.PlayerFormRendering;
import com.yeyito.littlechemistry.content.DynamicPlayerPose;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** First-person hand poses: moves each hand (arm and item), hides the arms, or shows the empty off-hand arm. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonFormMixin {
	@Inject(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", ordinal = 0, shift = At.Shift.AFTER))
	private void littleChemistry$poseHand(PlayerRenderState playerState, FirstPersonHandsAndItemsRenderState state,
			float partialTicks, float xRot, InteractionHand hand, float attack, ItemStack itemStack, float inverseArmHeight,
			PoseStack poseStack, SubmitNodeCollector nodes, int lightCoords, CallbackInfo info) {
		AvatarRenderState avatar = playerState.avatarRenderState;
		PlayerFormRendering.Frame frame = PlayerFormRendering.frame(avatar);
		if (frame == null) return;
		boolean mainHand = hand == InteractionHand.MAIN_HAND;
		HumanoidArm arm = mainHand ? avatar.mainArm : avatar.mainArm.getOpposite();
		PlayerFormRendering.transformHand(frame, arm, poseStack);
		if (!mainHand && itemStack.isEmpty() && !avatar.isInvisible
				&& PlayerFormRendering.arms(frame) == DynamicPlayerPose.FirstPersonArms.BOTH) {
			((FirstPersonHandsAccessor) this).littleChemistry$renderPlayerArm(poseStack, nodes, lightCoords,
					inverseArmHeight, attack, arm, playerState);
		}
	}

	@WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;renderPlayerArm(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;IFFLnet/minecraft/world/entity/HumanoidArm;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;)V"))
	private void littleChemistry$hideArm(FirstPersonHandsAndItemsRenderer renderer, PoseStack poseStack,
			SubmitNodeCollector nodes, int lightCoords, float inverseArmHeight, float attack, HumanoidArm arm,
			PlayerRenderState playerState, Operation<Void> original) {
		if (PlayerFormRendering.arms(PlayerFormRendering.frame(playerState.avatarRenderState))
				== DynamicPlayerPose.FirstPersonArms.HIDDEN) return;
		original.call(renderer, poseStack, nodes, lightCoords, inverseArmHeight, attack, arm, playerState);
	}
}
