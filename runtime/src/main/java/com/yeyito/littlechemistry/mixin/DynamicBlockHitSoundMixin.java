package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.sound.DynamicBlockSounds;
import com.yeyito.littlechemistry.sound.DynamicSoundRole;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mining hits play a generated block's {@code block.hit} sound, and a generated block being replaced is remembered
 * briefly so its break sound still finds its content after the block entity is gone.
 */
@Mixin(ClientLevel.class)
public abstract class DynamicBlockHitSoundMixin {
	@Inject(method = "playBreakingSound", at = @At("HEAD"))
	private void littleChemistry$enterHitSound(BlockPos pos, BlockState state, CallbackInfo callback) {
		DynamicBlockSounds.enter((ClientLevel)(Object)this, pos, state, DynamicSoundRole.BLOCK_HIT);
	}

	@Inject(method = "playBreakingSound", at = @At("RETURN"))
	private void littleChemistry$exitHitSound(BlockPos pos, BlockState state, CallbackInfo callback) {
		DynamicBlockSounds.exit();
	}

	@Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("HEAD"))
	private void littleChemistry$rememberSoundContent(BlockPos pos, BlockState newState, int updateFlags,
			int updateLimit, CallbackInfoReturnable<Boolean> callback) {
		ClientLevel level = (ClientLevel)(Object)this;
		if (level.getBlockState(pos).is(DynamicContentObjects.BLOCK)
				&& level.getBlockEntity(pos) instanceof DynamicBlockEntity entity && entity.contentId() != null) {
			DynamicBlockSounds.remember(pos, entity.contentId());
		}
	}
}
