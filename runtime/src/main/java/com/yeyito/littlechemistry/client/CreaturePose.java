package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicCarrierEntity;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import com.yeyito.littlechemistry.creature.DynamicMountSpec;
import com.yeyito.littlechemistry.creature.DynamicMovementStyle;
import net.minecraft.util.Mth;

/** Creature render inputs: rig sources and the whole-body swim/flight tilt. */
final class CreaturePose {
	/** Steepest whole-body tilt for swimmers and flyers. */
	static final float MAX_PITCH = 60.0F;

	private CreaturePose() {
	}

	static void extractSources(DynamicCarrierEntity entity, double[] sources) {
		sources[DynamicRigSource.SWIMMING.slot()] = entity.isInWater() && !entity.onGround() ? 1 : 0;
		sources[DynamicRigSource.FLYING.slot()] = airborneFlyer(entity) ? 1 : 0;
		sources[DynamicRigSource.SITTING.slot()] = entity.isInSittingPose() ? 1 : 0;
		sources[DynamicRigSource.BABY.slot()] = entity.isBaby() ? 1 : 0;
		sources[DynamicRigSource.SADDLED.slot()] = entity.isSaddled() ? 1 : 0;
		sources[DynamicRigSource.BOSS_PHASE.slot()] = entity.creaturePhase();
	}

	private static boolean airborneFlyer(DynamicCarrierEntity entity) {
		if (entity.onGround() || entity.isInWater()) return false;
		if (entity.movementStyle().flies()) return true;
		DynamicMountSpec mount = entity.mountSpec();
		return mount != null && mount.fly() && entity.isVehicle();
	}

	/** Swimmers pitch along their path in water; gliders, birds, and flying mounts pitch and bank in the air. */
	static void extractTilt(DynamicCarrierEntity entity, DynamicEntityRenderState state, float partialTick) {
		state.vehiclePitch = 0.0F;
		state.vehicleRoll = 0.0F;
		DynamicMovementStyle style = entity.movementStyle();
		boolean swimming = style.swims() && entity.isInWater() && !entity.onGround()
				&& style != DynamicMovementStyle.AMPHIBIOUS;
		boolean flying = (style == DynamicMovementStyle.GLIDE || style == DynamicMovementStyle.BIRD
				|| entity.mountSpec() != null && entity.mountSpec().fly()) && !entity.onGround() && !entity.isInWater();
		boolean ridingSwim = entity.isVehicle() && entity.isInWater() && entity.mountSpec() != null
				&& entity.mountSpec().swim();
		if (!swimming && !flying && !ridingSwim) return;
		state.vehiclePitch = pitch(entity.getX() - entity.xo, entity.getY() - entity.yo, entity.getZ() - entity.zo);
		state.vehicleRoll = entity.creatureRoll(partialTick);
	}

	/** Nose-down-positive degrees for a velocity, 0 when nearly still. */
	static float pitch(double dx, double dy, double dz) {
		double horizontal = Math.sqrt(dx * dx + dz * dz);
		if (horizontal * horizontal + dy * dy < 1.0E-4) return 0.0F;
		return Mth.clamp((float) (-Math.atan2(dy, horizontal) * Mth.RAD_TO_DEG), -MAX_PITCH, MAX_PITCH);
	}
}
