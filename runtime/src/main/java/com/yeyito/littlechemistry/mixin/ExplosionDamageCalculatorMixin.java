package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicBlockTraits;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/** Explosions see each generated block's own blast resistance instead of the shared carrier's. */
@Mixin(ExplosionDamageCalculator.class)
public abstract class ExplosionDamageCalculatorMixin {
	@Inject(method = "getBlockExplosionResistance", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$generatedBlockResistance(Explosion explosion, BlockGetter level, BlockPos position,
			BlockState state, FluidState fluid, CallbackInfoReturnable<Optional<Float>> result) {
		float resistance = DynamicBlockTraits.blastResistance(level, position, state);
		if (resistance >= 0.0F) result.setReturnValue(Optional.of(Math.max(resistance, fluid.getExplosionResistance())));
	}
}
