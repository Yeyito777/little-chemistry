package com.yeyito.littlechemistry.gameplay.mixin;

import com.yeyito.littlechemistry.space.SpaceAltitude;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Air thins above the build top, so vertical drag fades with altitude. Something that keeps accelerating upward builds
 * real speed (minutes to space instead of hours at the vanilla terminal velocity), and falling from space speeds up
 * until the thick air near the ground slows it again. Runs on both sides, so client-driven player motion agrees.
 */
@Mixin(LivingEntity.class)
public abstract class SpaceThinAirMixin {
	@Shadow public abstract boolean shouldDiscardFriction();

	@Shadow protected abstract float getAirDrag();

	@Inject(method = "travelInAir", at = @At("TAIL"))
	private void littleChemistry$thinAir(Vec3 input, CallbackInfo callback) {
		LivingEntity self = (LivingEntity) (Object) this;
		double y = self.getY();
		if (!(y > SpaceAltitude.ATMOSPHERE_START_Y) || shouldDiscardFriction()) return;
		float applied = getAirDrag(); // the vertical drag travelInAir just applied
		if (applied < 0.5F) return;
		float thin = SpaceAltitude.thinAirFriction(applied, y);
		Vec3 movement = self.getDeltaMovement();
		self.setDeltaMovement(movement.x, movement.y / applied * thin, movement.z);
	}
}
