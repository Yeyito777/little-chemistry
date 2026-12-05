package com.yeyito.littlechemistry.creature;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/** Bat-style wandering: darts toward a new nearby air spot every second or so, never settling. */
public final class FlutterGoal extends Goal {
	private final PathfinderMob mob;
	private BlockPos target;

	public FlutterGoal(PathfinderMob mob) {
		this.mob = mob;
		setFlags(EnumSet.of(Flag.MOVE));
	}

	@Override
	public boolean canUse() {
		return mob.getTarget() == null && !mob.isVehicle();
	}

	@Override
	public boolean requiresUpdateEveryTick() {
		return true;
	}

	@Override
	public void tick() {
		var random = mob.getRandom();
		if (target == null || random.nextInt(30) == 0 || target.closerToCenterThan(mob.position(), 2.0)
				|| !mob.level().isEmptyBlock(target)) {
			target = BlockPos.containing(mob.getX() + random.nextInt(7) - random.nextInt(7),
					mob.getY() + random.nextInt(6) - 2.0, mob.getZ() + random.nextInt(7) - random.nextInt(7));
		}
		double pace = Mth.clamp(mob.getAttributeValue(Attributes.FLYING_SPEED) * 1.2, 0.1, 1.0);
		double dx = target.getX() + 0.5 - mob.getX();
		double dy = target.getY() + 0.1 - mob.getY();
		double dz = target.getZ() + 0.5 - mob.getZ();
		Vec3 motion = mob.getDeltaMovement();
		mob.setDeltaMovement(motion.add((Math.signum(dx) * pace - motion.x) * 0.1,
				(Math.signum(dy) * pace * 1.4 - motion.y) * 0.1, (Math.signum(dz) * pace - motion.z) * 0.1));
		float yaw = (float) (Mth.atan2(mob.getDeltaMovement().z, mob.getDeltaMovement().x) * Mth.RAD_TO_DEG) - 90.0F;
		mob.setYRot(mob.getYRot() + Mth.wrapDegrees(yaw - mob.getYRot()));
		mob.yBodyRot = mob.getYRot();
	}
}
