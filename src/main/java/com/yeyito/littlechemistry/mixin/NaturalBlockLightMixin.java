package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.yeyito.littlechemistry.worldgen.NaturalWorldgen;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** A natural ore or plant glows with the light level of the invention bound to its slot. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class NaturalBlockLightMixin {
	@Shadow public abstract Block getBlock();

	@ModifyReturnValue(method = "getLightEmission", at = @At("RETURN"))
	private int littleChemistry$naturalLight(int original) {
		return NaturalWorldgen.lightEmission(getBlock(), original);
	}
}
