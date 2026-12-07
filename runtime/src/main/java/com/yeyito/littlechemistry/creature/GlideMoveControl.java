package com.yeyito.littlechemistry.creature;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Phantom-style flight: never stops, turns a few degrees a tick, speeds up on straights and slows in turns. With a
 * wanted point (a path, a target) it steers to it; idle it circles an anchor (its home or where it last idled).
 */
public final class GlideMoveControl extends MoveControl<Mob> {
	private float speed = 0.1F;
	private Vec3 anchor;
	private float orbit;
	private boolean idle = true;

	public GlideMoveControl(Mob mob) {
		super(mob);
	}

	private float cruise() {
		return (float) Mth.clamp(mob.getAttributeValue(Attributes.FLYING_SPEED) * 2.0, 0.15, 1.6);
	}

	@Override
	public void tick() {
		if (mob.horizontalCollision) {
			mob.setYRot(mob.getYRot() + 180.0F);
			speed = 0.1F;
		}
		Vec3 target;
		if (operation == Operation.MOVE_TO) {
			target = new Vec3(wantedX, wantedY, wantedZ);
			idle = false;
			if (mob.distanceToSqr(target) < 1.0) operation = Operation.WAIT;
		} else {
			if (!idle || anchor == null || anchor.distanceToSqr(mob.position()) > 64.0 * 64.0) {
				anchor = mob.hasHome() ? Vec3.atCenterOf(mob.getHomePosition()).add(0, 6, 0) : mob.position();
				idle = true;
			}
			orbit += 0.03F;
			double radius = 10.0 + 3.0 * Math.sin(orbit * 0.37);
			target = anchor.add(Math.cos(orbit) * radius, Math.sin(orbit * 0.5) * 2.0, Math.sin(orbit) * radius);
		}
		double dx = target.x - mob.getX();
		double dy = target.y - mob.getY();
		double dz = target.z - mob.getZ();
		double horizontal = Math.sqrt(dx * dx + dz * dz);
		if (horizontal > 1.0E-5) {
			double vertical = 1.0 - Math.abs(dy * 0.7) / horizontal;
			dx *= vertical;
			dz *= vertical;
			horizontal = Math.sqrt(dx * dx + dz * dz);
			double distance = Math.sqrt(dx * dx + dz * dz + dy * dy);
			float before = mob.getYRot();
			float heading = Mth.wrapDegrees((float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG));
			mob.setYRot(Mth.approachDegrees(Mth.wrapDegrees(mob.getYRot() + 90.0F), heading, 4.0F) - 90.0F);
			mob.yBodyRot = mob.getYRot();
			float max = cruise();
			speed = Mth.degreesDifferenceAbs(before, mob.getYRot()) < 3.0F
					? Mth.approach(speed, max, 0.005F * (max / Math.max(speed, 0.05F)))
					: Mth.approach(speed, max * 0.2F, 0.025F);
			float pitch = (float) -(Mth.atan2(-dy, horizontal) * Mth.RAD_TO_DEG);
			mob.setXRot(pitch);
			float yaw = mob.getYRot() + 90.0F;
			double xm = speed * Mth.cos(yaw * Mth.DEG_TO_RAD) * Math.abs(dx / distance);
			double zm = speed * Mth.sin(yaw * Mth.DEG_TO_RAD) * Math.abs(dz / distance);
			double ym = speed * Mth.sin(pitch * Mth.DEG_TO_RAD) * Math.abs(dy / distance);
			Vec3 movement = mob.getDeltaMovement();
			mob.setDeltaMovement(movement.add(new Vec3(xm, ym, zm).subtract(movement).scale(0.2)));
		}
	}

	/** The glide style's wander: nothing to choose, the control circles by itself; this only claims the MOVE flag. */
	public static final class CruiseGoal extends Goal {
		private final Mob mob;

		public CruiseGoal(Mob mob) {
			this.mob = mob;
			setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return mob.getTarget() == null && !mob.isVehicle();
		}

		@Override
		public void start() {
			mob.getNavigation().stop();
		}
	}
}
