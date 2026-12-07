package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.sound.DynamicBlockSounds;
import com.yeyito.littlechemistry.sound.DynamicSoundRole;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelEventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The block-destroyed level event (2001) plays a generated block's {@code block.break} sound. */
@Mixin(LevelEventHandler.class)
public abstract class DynamicBlockBreakSoundMixin {
	@Shadow @Final private ClientLevel level;

	@Inject(method = "levelEvent", at = @At("HEAD"))
	private void littleChemistry$enterBreakSound(int eventType, BlockPos pos, int data, CallbackInfo callback) {
		if (eventType == 2001) {
			DynamicBlockSounds.enter(level, pos, Block.stateById(data), DynamicSoundRole.BLOCK_BREAK);
		}
	}

	@Inject(method = "levelEvent", at = @At("RETURN"))
	private void littleChemistry$exitBreakSound(int eventType, BlockPos pos, int data, CallbackInfo callback) {
		if (eventType == 2001) DynamicBlockSounds.exit();
	}
}
