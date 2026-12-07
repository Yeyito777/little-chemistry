package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Generated block models may reach a block past their cell, and so may their collision: entities then also test
 * generated blocks just outside their own box, like vanilla does for fences and walls (the carrier's cached shape is
 * a plain cube, computed before any definition exists).
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateLargeCollisionMixin {
	@Shadow public abstract Block getBlock();

	@Inject(method = "hasLargeCollisionShape", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$generatedOverhang(CallbackInfoReturnable<Boolean> callback) {
		if (DynamicContentObjects.BLOCK != null && getBlock() == DynamicContentObjects.BLOCK) callback.setReturnValue(true);
	}
}
