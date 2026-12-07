package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yeyito.littlechemistry.live.LocalTime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;

/** Local time ({@link LocalTime}) for server entities and scheduled ticks. */
@Mixin(ServerLevel.class)
abstract class LocalTimeServerLevelMixin {
	@WrapMethod(method = "tickNonPassenger")
	private void littleChemistry$localTimeEntity(Entity entity, Operation<Void> original) {
		int ticks = LocalTime.entityTicks((ServerLevel) (Object) this, entity);
		if (ticks == 1) {
			original.call(entity);
			return;
		}
		for (int i = 0; i < ticks && !entity.isRemoved(); i++) original.call(entity);
	}

	@WrapMethod(method = "tickBlock")
	private void littleChemistry$localTimeBlock(BlockPos position, Block block, Operation<Void> original) {
		ServerLevel level = (ServerLevel) (Object) this;
		if (LocalTime.scheduledTickPaused(level, position)) {
			if (level.getBlockState(position).is(block)) level.scheduleTick(position, block, 1);
			return;
		}
		original.call(position, block);
	}

	@WrapMethod(method = "tickFluid")
	private void littleChemistry$localTimeFluid(BlockPos position, Fluid fluid, Operation<Void> original) {
		ServerLevel level = (ServerLevel) (Object) this;
		if (LocalTime.scheduledTickPaused(level, position)) {
			if (level.getFluidState(position).is(fluid)) level.scheduleTick(position, fluid, 1);
			return;
		}
		original.call(position, fluid);
	}
}
