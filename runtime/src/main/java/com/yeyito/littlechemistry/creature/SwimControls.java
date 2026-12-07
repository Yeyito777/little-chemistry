package com.yeyito.littlechemistry.creature;

import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;

/** Move controls for the swimming styles, after vanilla's fish, dolphin, and axolotl. */
public final class SwimControls {
	private SwimControls() {
	}

	public static MoveControl<?> moveControl(Mob mob, DynamicMovementStyle style) {
		return switch (style) {
			case FISH -> new FishMoveControl(mob);
			case AMPHIBIOUS -> new AmphibiousMoveControl(mob);
			default -> new SmoothSwimmingMoveControl<>(mob, 85, 10, 0.02F, 0.1F, true);
		};
	}

	/** Vanilla's fish control: eases speed, steers yaw, and pushes vertically toward the wanted point. */
	static final class FishMoveControl extends MoveControl<Mob> {
		FishMoveControl(Mob mob) {
			super(mob);
		}

		@Override
		public void tick() {
			if (mob.isEyeInFluid(FluidTags.WATER)) mob.setDeltaMovement(mob.getDeltaMovement().add(0.0, 0.005, 0.0));
			if (operation == Operation.MOVE_TO && !mob.getNavigation().isDone()) {
				float target = (float) (speedModifier * mob.getAttributeValue(Attributes.MOVEMENT_SPEED));
				mob.setSpeed(Mth.lerp(0.125F, mob.getSpeed(), target));
				double xd = wantedX - mob.getX();
				double yd = wantedY - mob.getY();
				double zd = wantedZ - mob.getZ();
				if (yd != 0.0) {
					double dd = Math.sqrt(xd * xd + yd * yd + zd * zd);
					mob.setDeltaMovement(mob.getDeltaMovement().add(0.0, mob.getSpeed() * (yd / dd) * 0.1, 0.0));
				}
				if (xd != 0.0 || zd != 0.0) {
					float yaw = (float) (Mth.atan2(zd, xd) * Mth.RAD_TO_DEG) - 90.0F;
					mob.setYRot(rotlerp(mob.getYRot(), yaw, 90.0F));
					mob.yBodyRot = mob.getYRot();
				}
			} else {
				mob.setSpeed(0.0F);
			}
		}
	}

	/** Smooth 3D swimming in water, ordinary walking (with step-up jumps) on land. */
	static final class AmphibiousMoveControl extends MoveControl<Mob> {
		private final SmoothSwimmingMoveControl<Mob> swim;
		private final MoveControl<Mob> walk;

		AmphibiousMoveControl(Mob mob) {
			super(mob);
			swim = new SmoothSwimmingMoveControl<>(mob, 85, 10, 0.1F, 1.0F, false);
			walk = new MoveControl<>(mob);
		}

		@Override
		public void tick() {
			MoveControl<Mob> active = mob.isInWater() ? swim : walk;
			if (operation == Operation.MOVE_TO) {
				active.setWantedPosition(wantedX, wantedY, wantedZ, speedModifier);
				operation = Operation.WAIT;
			}
			active.tick();
		}

		@Override
		public boolean hasWanted() {
			return super.hasWanted() || swim.hasWanted() || walk.hasWanted();
		}
	}
}
