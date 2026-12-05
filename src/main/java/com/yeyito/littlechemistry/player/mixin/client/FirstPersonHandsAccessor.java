package com.yeyito.littlechemistry.player.mixin.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.entity.HumanoidArm;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public interface FirstPersonHandsAccessor {
	@Invoker("renderPlayerArm")
	void littleChemistry$renderPlayerArm(PoseStack poseStack, SubmitNodeCollector nodes, int lightCoords,
			float inverseArmHeight, float attack, HumanoidArm arm, PlayerRenderState playerState);
}
