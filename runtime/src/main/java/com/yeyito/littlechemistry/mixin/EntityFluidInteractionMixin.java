package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.fluid.DynamicFluids;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityFluidInteraction;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.HashSet;
import java.util.Set;

/** Entities accumulate the current of generated fluids like water's and lava's. */
@Mixin(EntityFluidInteraction.class)
public abstract class EntityFluidInteractionMixin {
	@ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
	private static Set<TagKey<Fluid>> littleChemistry$generatedFluidCurrent(Set<TagKey<Fluid>> fluids) {
		if (fluids.contains(DynamicFluids.TAG)) return fluids;
		Set<TagKey<Fluid>> extended = new HashSet<>(fluids);
		extended.add(DynamicFluids.TAG);
		return extended;
	}
}
