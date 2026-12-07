package com.yeyito.littlechemistry.client.ambience.mixin;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A tinted blit with a chosen sampler (a repeating one), so film grain is one quad rather than a blit per tile. */
@Mixin(GuiGraphicsExtractor.class)
public interface AtmosphereGuiBlitInvoker {
	@Invoker("innerBlit")
	void littlechemistry$blit(RenderPipeline pipeline, GpuTextureView texture, GpuSampler sampler, int x0, int y0,
			int x1, int y1, float u0, float u1, float v0, float v1, int color);
}
