package com.yeyito.littlechemistry.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.ResourceHandle;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.yeyito.littlechemistry.client.screenfx.ScreenFxPost;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/**
 * Feeds Little Chemistry's screen-effect post passes their per-frame parameters: vanilla post uniforms are fixed at
 * load, so a pass that declares the {@code LcScreenFx} block gets a small mappable ring buffer written every frame.
 */
@Mixin(PostPass.class)
public abstract class ScreenFxPostPassMixin {
	@Shadow @Final private Map<String, GpuBuffer> customUniforms;
	@Unique private MappableRingBuffer littleChemistry$fxBuffer;
	@Unique private GpuBuffer littleChemistry$fxOriginal;

	@Inject(method = "addToFrame", at = @At("HEAD"))
	private void littleChemistry$writeScreenFx(FrameGraphBuilder frame, Map<Identifier, ResourceHandle<RenderTarget>> targets,
			GpuBufferSlice shaderOrthoMatrix, CallbackInfo ci) {
		if (littleChemistry$fxOriginal == null) {
			GpuBuffer original = customUniforms.get(ScreenFxPost.UNIFORM_BLOCK);
			if (original == null) return;
			littleChemistry$fxOriginal = original;
			littleChemistry$fxBuffer = new MappableRingBuffer(() -> "Little Chemistry screen fx", 130,
					ScreenFxPost.UNIFORM_SIZE);
		} else {
			littleChemistry$fxBuffer.rotate();
		}
		GpuBuffer current = littleChemistry$fxBuffer.currentBuffer();
		try (GpuBufferSlice.MappedView view = current.map(false, true)) {
			ScreenFxPost.write(view.data());
		}
		customUniforms.put(ScreenFxPost.UNIFORM_BLOCK, current);
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void littleChemistry$closeScreenFx(CallbackInfo ci) {
		if (littleChemistry$fxOriginal == null) return;
		customUniforms.put(ScreenFxPost.UNIFORM_BLOCK, littleChemistry$fxOriginal);
		littleChemistry$fxBuffer.close();
		littleChemistry$fxBuffer = null;
		littleChemistry$fxOriginal = null;
	}
}
