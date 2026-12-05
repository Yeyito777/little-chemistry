package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.sound.DynamicBlockSounds;
import com.yeyito.littlechemistry.sound.DynamicSoundRole;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Footsteps on a generated block play its {@code block.step} sound (every entity's step path goes through here). */
@Mixin(Entity.class)
public abstract class DynamicBlockStepSoundMixin {
	@Inject(method = "walkingStepSound", at = @At("HEAD"))
	private void littleChemistry$enterStepSound(BlockPos onPos, BlockState onState, CallbackInfo callback) {
		DynamicBlockSounds.enter(((Entity)(Object)this).level(), onPos, onState, DynamicSoundRole.BLOCK_STEP);
	}

	@Inject(method = "walkingStepSound", at = @At("RETURN"))
	private void littleChemistry$exitStepSound(BlockPos onPos, BlockState onState, CallbackInfo callback) {
		DynamicBlockSounds.exit();
	}
}
