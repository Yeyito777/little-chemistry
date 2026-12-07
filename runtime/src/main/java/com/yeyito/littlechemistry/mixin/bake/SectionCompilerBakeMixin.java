package com.yeyito.littlechemistry.mixin.bake;

import com.mojang.blaze3d.vertex.VertexSorting;
import com.yeyito.littlechemistry.client.BakedBlocksHooks;
import net.minecraft.client.renderer.SectionBufferBuilderPack;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.client.renderer.chunk.SectionCompiler;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Generated blocks whose whole look is in the section mesh are left out of the section's block-entity list, so the
 * renderer never visits them per frame. Also times section meshing for {@code /lcbake stats}.
 */
@Mixin(SectionCompiler.class)
public abstract class SectionCompilerBakeMixin {
	@Inject(method = "compile", at = @At("HEAD"))
	private void littleChemistry$compileStarted(SectionPos sectionPos, RenderSectionRegion region,
			VertexSorting vertexSorting, SectionBufferBuilderPack builders,
			CallbackInfoReturnable<SectionCompiler.Results> callback) {
		BakedBlocksHooks.compileStarted();
	}

	@Inject(method = "compile", at = @At("RETURN"))
	private void littleChemistry$compileFinished(SectionPos sectionPos, RenderSectionRegion region,
			VertexSorting vertexSorting, SectionBufferBuilderPack builders,
			CallbackInfoReturnable<SectionCompiler.Results> callback) {
		BakedBlocksHooks.compileFinished(sectionPos.asLong());
	}

	@Inject(method = "handleBlockEntity", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$skipBakedBlockEntity(SectionCompiler.Results results, BlockEntity blockEntity,
			CallbackInfo callback) {
		if (BakedBlocksHooks.leaveOut(blockEntity)) callback.cancel();
	}
}
