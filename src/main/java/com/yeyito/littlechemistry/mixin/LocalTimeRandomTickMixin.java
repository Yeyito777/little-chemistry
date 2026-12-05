package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.yeyito.littlechemistry.live.LocalTime;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/** Local time ({@link LocalTime}) for random block ticks. Extra ticks go to whatever block is there by then. */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class LocalTimeRandomTickMixin {
	@WrapMethod(method = "randomTick")
	private void littleChemistry$localTime(ServerLevel level, BlockPos position, RandomSource random,
			Operation<Void> original) {
		int ticks = LocalTime.randomTicks(level, position, random);
		if (ticks == 1) {
			original.call(level, position, random);
			return;
		}
		if (ticks == 0) return;
		original.call(level, position, random);
		LocalTime.unscaled(() -> {
			for (int i = 1; i < ticks; i++) {
				BlockState now = level.getBlockState(position);
				if (!now.isRandomlyTicking()) return;
				now.randomTick(level, position, random);
			}
		});
	}
}
