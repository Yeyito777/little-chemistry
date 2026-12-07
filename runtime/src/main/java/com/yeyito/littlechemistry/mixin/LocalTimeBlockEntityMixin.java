package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yeyito.littlechemistry.live.LocalTime;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Local time ({@link LocalTime}) for ticking block entities, on the server and the client. */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
abstract class LocalTimeBlockEntityMixin {
	@Shadow
	@Final
	private BlockEntity blockEntity;

	@Shadow
	public abstract BlockPos getPos();

	@WrapMethod(method = "tick")
	private void littleChemistry$localTime(Operation<Void> original) {
		int ticks = LocalTime.blockEntityTicks(blockEntity.getLevel(), getPos());
		if (ticks == 1) {
			original.call();
			return;
		}
		for (int i = 0; i < ticks && !blockEntity.isRemoved(); i++) original.call();
	}
}
