package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.yeyito.littlechemistry.content.DynamicBlockOcclusion;
import com.yeyito.littlechemistry.content.DynamicCarrierBlock;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;

/**
 * Fluid faces against generated blocks. The shared carrier state cannot occlude, so without this water drew its faces
 * into every generated block beside it, washing them blue. The block entity at the neighbour decides instead: opaque
 * parts hide the face like a vanilla block of that shape, and see-through blocks get the overlay sprite like glass.
 */
@Mixin(FluidRenderer.class)
public abstract class FluidRendererMixin {
	@WrapOperation(method = "tesselate", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/block/FluidRenderer;isFaceOccludedByNeighbor(Lnet/minecraft/core/Direction;FLnet/minecraft/world/level/block/state/BlockState;)Z"))
	private boolean littleChemistry$occludeByGeneratedBlock(Direction direction, float height,
			BlockState neighbor, Operation<Boolean> original,
			@Local(argsOnly = true) BlockAndTintGetter level, @Local(argsOnly = true) BlockPos position) {
		if (neighbor.getBlock() instanceof DynamicCarrierBlock) {
			return DynamicBlockOcclusion.hidesFluidFace(level, position.relative(direction), neighbor, direction, height);
		}
		return original.call(direction, height, neighbor);
	}

	@WrapOperation(method = "tesselate", constant = @Constant(classValue = HalfTransparentBlock.class))
	private boolean littleChemistry$overlayAgainstSeeThroughBlock(Object block, Operation<Boolean> original,
			@Local(argsOnly = true) BlockAndTintGetter level, @Local(argsOnly = true) BlockPos position,
			@Local Direction faceDirection) {
		return original.call(block) || block instanceof DynamicCarrierBlock
				&& DynamicBlockOcclusion.seeThrough(level, position.relative(faceDirection));
	}
}
