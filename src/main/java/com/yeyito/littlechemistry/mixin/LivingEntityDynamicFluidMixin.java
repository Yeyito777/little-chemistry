package com.yeyito.littlechemistry.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.yeyito.littlechemistry.content.DynamicFluidSpec;
import com.yeyito.littlechemistry.fluid.DynamicFluidMovement;
import com.yeyito.littlechemistry.fluid.DynamicFluidPhysics;
import com.yeyito.littlechemistry.fluid.DynamicFluids;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Living entities swim in generated fluids by the fluid's viscosity and density (dense fluids float bodies at their
 * surface), and drown in them when the fluid says so, through vanilla's own air supply.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityDynamicFluidMixin {
	@Shadow protected boolean jumping;

	@Shadow public abstract boolean isAffectedByFluids();

	@Shadow public abstract boolean onClimbable();

	@Shadow public abstract boolean isFallFlying();

	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void littleChemistry$travelInGeneratedFluid(Vec3 input, CallbackInfo callback) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!isAffectedByFluids() || self.isInWater() || self.isInLava() || isFallFlying()) return;
		if (self instanceof Player player && player.getAbilities().flying) return;
		if (!DynamicFluidMovement.inGeneratedFluid(self)) return;
		DynamicFluidSpec spec = DynamicFluidMovement.dominant(self);
		if (spec == null) return;
		double height = self.getFluidHeight(DynamicFluids.TAG);
		double oldY = self.getY();
		self.moveRelative(DynamicFluidPhysics.moveSpeed(spec.viscosity()), input);
		self.move(MoverType.SELF, self.getDeltaMovement());
		Vec3 movement = self.getDeltaMovement();
		if (self.horizontalCollision && onClimbable()) movement = new Vec3(movement.x, 0.2, movement.z);
		double submerged = height / Math.max(0.1, self.getBbHeight());
		double vertical = DynamicFluidPhysics.verticalAcceleration(self.getGravity(), spec.density(), submerged);
		if (jumping && height > self.getFluidJumpThreshold()) vertical += DynamicFluidPhysics.swimUp(spec.viscosity());
		double horizontalDrag = DynamicFluidPhysics.horizontalDrag(spec.viscosity(), self.isSprinting());
		movement = new Vec3(movement.x * horizontalDrag,
				(movement.y + vertical) * DynamicFluidPhysics.verticalDrag(spec.viscosity()),
				movement.z * horizontalDrag);
		self.setDeltaMovement(movement);
		if (self.horizontalCollision && self.isFree(movement.x, movement.y + 0.6 - self.getY() + oldY, movement.z)) {
			self.setDeltaMovement(movement.x, 0.3, movement.z);
		}
		callback.cancel();
	}

	@WrapOperation(method = "baseTick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/LivingEntity;isEyeInFluid(Lnet/minecraft/tags/TagKey;)Z"))
	private boolean littleChemistry$drownInGeneratedFluid(LivingEntity self, TagKey<Fluid> fluid,
			Operation<Boolean> original) {
		if (original.call(self, fluid)) return true;
		if (fluid != FluidTags.WATER) return false;
		DynamicFluidSpec spec = DynamicFluidMovement.atEyes(self);
		return spec != null && spec.drowns();
	}
}
