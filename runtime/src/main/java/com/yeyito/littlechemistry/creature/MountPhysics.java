package com.yeyito.littlechemistry.creature;

import net.minecraft.util.Mth;

/**
 * Ridden movement of a mount, pure so it is unit tested. Walking uses vanilla ground travel at
 * {@link #walkAttribute}; flying and swimming steer the velocity toward the rider's input along their view.
 * Velocities are blocks per tick.
 */
public final class MountPhysics {
	/** Vanilla ground travel reaches about 43 blocks/s per unit of movement speed (a 0.3375 horse runs ~14.5). */
	static final double BLOCKS_PER_SECOND_PER_SPEED = 43.17;
	static final double GRAVITY = 0.08;

	public enum Mode { WALK, FLY, SWIM }

	public static final class Motion {
		public double vx;
		public double vy;
		public double vz;

		public Motion(double vx, double vy, double vz) {
			this.vx = vx;
			this.vy = vy;
			this.vz = vz;
		}
	}

	private MountPhysics() {
	}

	public static Mode mode(DynamicMountSpec mount, boolean onGround, boolean inWater, boolean jump) {
		if (inWater && mount.swim()) return Mode.SWIM;
		if (mount.fly() && !inWater && (!onGround || jump)) return Mode.FLY;
		return Mode.WALK;
	}

	/** Movement-speed value for vanilla ground travel that gives {@code mount.speed()} blocks/s (galloping: x sprint). */
	public static double walkAttribute(DynamicMountSpec mount, boolean galloping) {
		return mount.speed() * (galloping ? mount.sprintMultiplier() : 1.0) / BLOCKS_PER_SECOND_PER_SPEED;
	}

	/** Launch speed that peaks {@code blocks} high under vanilla gravity and drag. */
	public static double jumpVelocity(double blocks) {
		double velocity = 0.0;
		double low = 0.0;
		double high = 3.0;
		for (int iteration = 0; iteration < 40; iteration++) {
			velocity = (low + high) / 2.0;
			if (apex(velocity) < blocks) low = velocity;
			else high = velocity;
		}
		return velocity;
	}

	static double apex(double velocity) {
		double height = 0.0;
		double v = velocity;
		while (v > 0.0) {
			height += v;
			v = (v - GRAVITY) * 0.98;
		}
		return height;
	}

	/**
	 * Steers a flying or swimming mount. Forward/strafe are -1..1 relative to the rider's yaw; jump climbs (or rises),
	 * looking down while moving forward dives, and with nothing pressed a flyer glides slowly down. A spent mount
	 * ({@code fresh} false) cannot climb or gallop.
	 */
	public static void steer(DynamicMountSpec mount, Mode mode, float forward, float strafe, boolean jump,
			boolean sprint, boolean fresh, float yaw, float pitch, Motion motion) {
		double speed = mount.speed() / 20.0 * (sprint && fresh ? mount.sprintMultiplier() : 1.0);
		if (forward < 0.0F) forward *= 0.4F;
		double radians = yaw * Mth.DEG_TO_RAD;
		double sin = Math.sin(radians);
		double cos = Math.cos(radians);
		double look = Mth.clamp(pitch, -80.0F, 80.0F) * Mth.DEG_TO_RAD;
		double horizontal = forward * Math.cos(look);
		double tx = (-sin * horizontal + cos * -strafe * 0.7) * speed;
		double tz = (cos * horizontal + sin * -strafe * 0.7) * speed;
		double ty = -Math.sin(look) * forward * speed;
		if (jump && (mode == Mode.SWIM || fresh)) ty = Math.max(ty, speed * 0.6);
		else if (mode == Mode.FLY && forward == 0.0F && !jump) ty = Math.min(ty, -0.04);
		double response = mode == Mode.SWIM ? 0.12 : 0.15;
		motion.vx += (tx - motion.vx) * response;
		motion.vy += (ty - motion.vy) * response;
		motion.vz += (tz - motion.vz) * response;
	}

	/** Action-bar text for the rider. */
	public static String staminaBar(double fraction, boolean exhausted) {
		int filled = (int) Math.round(Mth.clamp(fraction, 0.0, 1.0) * 10.0);
		return (exhausted ? "Exhausted " : "Stamina ") + "|".repeat(filled) + ".".repeat(10 - filled);
	}
}
