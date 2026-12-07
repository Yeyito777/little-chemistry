package com.yeyito.littlechemistry.mixin;

import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.fluid.DynamicFluidMovement;
import com.yeyito.littlechemistry.fluid.DynamicFluidPhysics;
import com.yeyito.littlechemistry.fluid.DynamicFluids;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Generated fluids break falls and push entities along their flow, scaled by viscosity. */
@Mixin(Entity.class)
public abstract class EntityDynamicFluidMixin {
	@Shadow @Final private EntityFluidInteraction fluidInteraction;

	@Shadow public abstract boolean isPushedByFluid();

	@Shadow public abstract void resetFallDistance();

	@Shadow public double fallDistance;

	@Inject(method = "updateFluidInteraction", at = @At("TAIL"))
	private void littleChemistry$generatedFluid(CallbackInfoReturnable<Boolean> callback) {
		Entity self = (Entity) (Object) this;
		if (!DynamicFluidMovement.inGeneratedFluid(self)) return;
		DynamicFluidSpec spec = DynamicFluidMovement.dominant(self);
		if (spec == null) return;
		if (spec.density() >= 500) resetFallDistance();
		else fallDistance *= 0.5;
		if (isPushedByFluid()) {
			fluidInteraction.applyCurrentTo(DynamicFluids.TAG, self, DynamicFluidPhysics.currentScale(spec.viscosity()));
		}
	}
}
