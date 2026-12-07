package com.yeyito.littlechemistry.mixin;

import com.mojang.blaze3d.vertex.QuadInstance;
import com.yeyito.littlechemistry.client.screenfx.DynamicLights;
import com.yeyito.littlechemistry.screenfx.DynamicLightField;
import net.minecraft.client.renderer.block.BlockModelLighter;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.block.BlockAndTintGetter;

import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Coloured moving light: meshed block faces it dominates take on its colour (white light leaves them alone). */
@Mixin(BlockModelLighter.class)
public abstract class DynamicLightTintMixin {
	@Inject(method = "prepareQuadAmbientOcclusion", at = @At("TAIL"))
	private void littleChemistry$tintSmooth(BlockAndTintGetter level, BlockState state, BlockPos centerPosition,
			BakedQuad quad, QuadInstance output, CallbackInfo ci) {
		littleChemistry$tint(level, centerPosition, quad, output);
	}

	@Inject(method = "prepareQuadFlat", at = @At("TAIL"))
	private void littleChemistry$tintFlat(BlockAndTintGetter level, BlockState state, BlockPos pos, int lightCoords,
			BakedQuad quad, QuadInstance output, CallbackInfo ci) {
		littleChemistry$tint(level, pos, quad, output);
	}

	private static void littleChemistry$tint(BlockAndTintGetter level, BlockPos pos, BakedQuad quad, QuadInstance output) {
		if (!DynamicLights.field().anyTinted()) return;
		BlockPos face = quad.direction() == null ? pos : pos.relative(quad.direction());
		int tint = DynamicLights.quadTint(level, face);
		if (tint == 0) return;
		for (int vertex = 0; vertex < 4; vertex++) {
			output.setColor(vertex, DynamicLightField.applyTint(output.getColor(vertex), tint, 1.0F));
		}
	}
}
