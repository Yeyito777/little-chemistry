package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yeyito.littlechemistry.live.TickGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A block-entity tick that fails inside Little Chemistry code is skipped instead of crashing the game (see TickGuard). */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
abstract class BlockEntityTickGuardMixin {
	@WrapOperation(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/entity/BlockEntityTicker;tick(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/block/entity/BlockEntity;)V"))
	private void littleChemistry$guardBlockEntityTick(BlockEntityTicker<BlockEntity> ticker, Level level, BlockPos pos,
			BlockState state, BlockEntity blockEntity, Operation<Void> original) {
		try {
			original.call(ticker, level, pos, state, blockEntity);
		} catch (Throwable failure) {
			TickGuard.handle(failure, "block entity");
		}
	}
}
