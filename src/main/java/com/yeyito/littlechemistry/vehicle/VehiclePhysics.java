package com.yeyito.littlechemistry.vehicle;

import com.yeyito.littlechemistry.behavior.VehicleInput;
import com.yeyito.littlechemistry.content.DynamicVehicleSpec;

/**
 * The built-in vehicle handling, one tick at a time. Pure arithmetic so it can be unit tested and so the pilot's
 * client (which simulates a ridden vehicle) and the server (which simulates it when nobody drives) agree exactly.
 * Velocities are blocks per tick; angles are Minecraft degrees (yaw 0 faces +z and grows turning right, pitch grows
 * nose down). Yaw is never wrapped, so renderers interpolating it linearly never spin.
 */
public final class VehiclePhysics {
	public static final double GRAVITY = 0.08;
	public static final double TICKS_PER_SECOND = 20.0;
	/** Hull depth below the waterline at which a floating vehicle rests. */
	static final double FLOAT_DEPTH = 0.4;
	/** Hard ceiling on speed per tick in any direction. */
	public static final double MAX_STEP = DynamicVehicleSpec.MAX_SPEED / TICKS_PER_SECOND;
	/** Throttle change per tick while W or S is held: two seconds from idle to full. */
	static final float THROTTLE_STEP = 0.025F;

	private VehiclePhysics() {
	}

	/**
	 * Where the vehicle is: {@code waterDepth} is how far its bottom is below the water surface (0 when dry),
	 * {@code airDensity} is 1 below the build top and thins toward space, {@code horizontalLimit} is the most it may
	 * move sideways per tick (the server's movement check).
	 */
	public record Environment(boolean onGround, double waterDepth, double height, double airDensity,
			double horizontalLimit) {
		boolean inWater() {
			return waterDepth > 0.0;
		}
	}

	/** Mutable motion carried from tick to tick. */
	public static final class Motion {
		public double vx;
		public double vy;
		public double vz;
		public float yaw;
		public float pitch;
		public float throttle;

		public double speed() {
			return Math.sqrt(vx * vx + vy * vy + vz * vz);
		}
	}

	/**
	 * Advances {@code motion} by one tick. {@code power} scales thrust and top speed (0 = engine off, e.g. out of
	 * fuel); {@code lookYaw}/{@code lookPitch} are the pilot's view, which steers aircraft.
	 */
	public static void step(DynamicVehicleSpec spec, VehicleInput input, double power, Environment environment,
			Motion motion, float lookYaw, float lookPitch, boolean piloted) {
		VehicleInput in = piloted ? input : VehicleInput.NONE;
		double effectivePower = Math.max(0.0, power);
		switch (spec.mode()) {
			case GROUND -> ground(spec, in, effectivePower, environment, motion);
			case BOAT -> boat(spec, in, effectivePower, environment, motion, false);
			case SUBMARINE -> boat(spec, in, effectivePower, environment, motion, true);
			case PLANE -> plane(spec, in, effectivePower, environment, motion, lookYaw, lookPitch, piloted);
			case HOVER -> hover(spec, in, effectivePower, environment, motion, lookYaw, piloted);
		}
		clampSpeed(motion, environment.horizontalLimit());
	}

	/** How hard the engine works this tick, 0..1, for fuel burn and engine sound. */
	public static double demand(DynamicVehicleSpec spec, VehicleInput input, float throttle, boolean airborne) {
		double driving = Math.max(Math.abs(input.forward()), Math.abs(input.strafe()) * 0.3);
		return switch (spec.mode()) {
			case PLANE -> throttle;
			case HOVER -> Math.max(airborne ? 0.5 : 0.0, Math.max(driving, input.jump() ? 1.0 : input.down() ? 0.3 : 0.0));
			case SUBMARINE -> Math.max(driving, input.jump() || input.down() ? 1.0 : 0.0);
			default -> driving;
		};
	}

	private static void ground(DynamicVehicleSpec spec, VehicleInput in, double power, Environment env, Motion m) {
		double top = spec.topSpeed() / TICKS_PER_SECOND;
		double acc = spec.acceleration() / (TICKS_PER_SECOND * TICKS_PER_SECOND);
		double[] split = split(m);
		double speed = split[0];
		double lateral = split[1];
		if (env.onGround()) {
			double grip = env.inWater() ? 0.25 : 1.0;
			speed = drive(speed, in.forward(), acc * power * grip, acc * 2.0, top * power, top * power * 0.35);
			m.yaw += (float) (spec.turnRate() / TICKS_PER_SECOND * in.strafe()
					* clamp(Math.abs(speed) / (0.25 * top), 0.0, 1.0) * (speed < 0.0 ? -1.0 : 1.0));
			lateral *= 1.0 - spec.grip();
		} else {
			speed *= 0.99;
			lateral *= 0.99;
		}
		if (env.inWater()) {
			speed *= 0.85;
			lateral *= 0.85;
		}
		compose(m, speed, lateral);
		vertical(spec, env, m);
	}

	private static void boat(DynamicVehicleSpec spec, VehicleInput in, double power, Environment env, Motion m,
			boolean submarine) {
		double top = spec.topSpeed() / TICKS_PER_SECOND;
		double acc = spec.acceleration() / (TICKS_PER_SECOND * TICKS_PER_SECOND);
		double turn = spec.turnRate() / TICKS_PER_SECOND;
		double[] split = split(m);
		double speed = split[0];
		double lateral = split[1];
		if (env.inWater()) {
			speed = drive(speed, in.forward(), acc * power, acc * 1.5, top * power, top * power * 0.4);
			if (in.forward() == 0.0F) speed *= 0.97;
			// Boats turn in place, faster once moving.
			m.yaw += (float) (turn * in.strafe()
					* (0.4 + 0.6 * clamp(Math.abs(speed) / (0.3 * top), 0.0, 1.0)));
			lateral *= 1.0 - spec.grip();
		} else if (env.onGround()) {
			// Beached: crawls like a vanilla boat on land.
			speed = drive(speed * 0.6, in.forward(), acc * power * 0.1, acc, top * power * 0.1, top * power * 0.05);
			m.yaw += (float) (turn * 0.3 * in.strafe());
			lateral *= 0.5;
		} else {
			speed *= 0.99;
			lateral *= 0.99;
		}
		compose(m, speed, lateral);
		if (submarine && env.inWater() && power > 0.0) {
			double climb = spec.climbRate() / TICKS_PER_SECOND * power;
			boolean submerged = env.waterDepth() >= env.height() - 0.05;
			Double target = null;
			if (in.down()) target = -climb;
			else if (in.jump() && submerged) target = climb;
			else if (submerged && !in.jump()) target = 0.0;
			if (target != null) {
				double change = Math.max(acc, climb * 0.15);
				m.vy += clamp(target - m.vy, -change, change);
				return;
			}
		}
		vertical(spec, env, m);
	}

	private static void plane(DynamicVehicleSpec spec, VehicleInput in, double power, Environment env, Motion m,
			float lookYaw, float lookPitch, boolean piloted) {
		double top = spec.topSpeed() / TICKS_PER_SECOND;
		double acc = spec.acceleration() / (TICKS_PER_SECOND * TICKS_PER_SECOND);
		double stall = spec.stallSpeed() / TICKS_PER_SECOND;
		float turn = (float) (spec.turnRate() / TICKS_PER_SECOND);
		double density = env.airDensity();
		m.throttle = piloted ? (float) clamp(m.throttle + in.forward() * THROTTLE_STEP, 0.0, 1.0) : 0.0F;

		double[] forward = forward(m.yaw, m.pitch);
		double air = dot(m, forward);
		boolean supported = env.onGround() || env.inWater();
		if (supported) {
			// Taxiing: A/D steer; at rotation speed the nose follows the pilot's view up for take-off.
			m.yaw += (float) (turn * 0.5 * in.strafe() * clamp(Math.abs(air) / (0.2 * stall), 0.3, 1.0));
			float targetPitch = piloted && air >= stall * 0.8 ? (float) clamp(lookPitch, -30.0, 0.0) : 0.0F;
			m.pitch = approach(m.pitch, targetPitch, turn * 0.5F);
		} else if (piloted) {
			// Flies where the pilot looks; control authority fades below stall speed.
			float authority = (float) clamp(air / stall, 0.25, 1.0);
			m.yaw = approachAngle(m.yaw, lookYaw, turn * authority);
			m.pitch = approach(m.pitch, (float) clamp(lookPitch, -89.0, 89.0), turn * authority);
		} else {
			m.pitch = approach(m.pitch, 10.0F, turn * 0.25F);
		}

		forward = forward(m.yaw, m.pitch);
		air = dot(m, forward);
		double engineAir = spec.rocket() ? 1.0 : density;
		double thrust = acc * m.throttle * power * engineAir;
		// Quadratic drag: at full throttle in normal air the plane settles at topSpeed.
		double drag = acc * (air / top) * Math.abs(air / top) * density;
		m.vx += forward[0] * (thrust - drag);
		m.vy += forward[1] * (thrust - drag);
		m.vz += forward[2] * (thrust - drag);

		// Wings: lift grows with airspeed squared until it carries the weight in level flight, and turns slip into
		// forward motion, so the plane goes where its nose points. A steep climb costs speed unless thrust beats
		// gravity (rockets).
		double lift = GRAVITY * Math.min(1.0, square(Math.max(0.0, air) / stall)) * density
				* Math.cos(Math.toRadians(m.pitch));
		m.vy += lift - GRAVITY;
		double align = 0.2 * clamp(air / stall, 0.0, 1.0) * Math.min(1.0, density);
		if (align > 0.0) {
			double speed = m.speed();
			m.vx += (forward[0] * speed - m.vx) * align;
			m.vy += (forward[1] * speed - m.vy) * align;
			m.vz += (forward[2] * speed - m.vz) * align;
		}

		if (env.onGround()) {
			double[] split = split(m);
			double rolling = split[0];
			if (m.throttle == 0.0F && in.forward() < 0.0F) rolling *= 0.85;
			else rolling -= Math.signum(rolling) * Math.min(Math.abs(rolling), acc * 0.05);
			compose(m, rolling, split[1] * (1.0 - spec.grip()));
		}
		if (env.inWater()) {
			m.vx *= 0.96;
			m.vz *= 0.96;
			if (spec.floats()) m.vy = buoyancy(m.vy, env.waterDepth(), env.height());
		}
	}

	private static void hover(DynamicVehicleSpec spec, VehicleInput in, double power, Environment env, Motion m,
			float lookYaw, boolean piloted) {
		double density = env.airDensity();
		double lift = spec.rocket() ? 1.0 : density;
		if (!piloted || power <= 0.0 || lift < 0.05) {
			// Engine off: settles gently like a balloon losing lift.
			m.vx *= 0.95;
			m.vz *= 0.95;
			m.vy = (m.vy - GRAVITY) * 0.8;
			m.pitch = approach(m.pitch, 0.0F, 2.0F);
			if (env.inWater() && spec.floats()) m.vy = buoyancy(m.vy, env.waterDepth(), env.height());
			return;
		}
		double top = spec.topSpeed() / TICKS_PER_SECOND * power;
		double acc = spec.acceleration() / (TICKS_PER_SECOND * TICKS_PER_SECOND) * power * lift;
		double climb = spec.climbRate() / TICKS_PER_SECOND * power;
		m.yaw = approachAngle(m.yaw, lookYaw, (float) (spec.turnRate() / TICKS_PER_SECOND));

		double yaw = Math.toRadians(m.yaw);
		double fx = -Math.sin(yaw), fz = Math.cos(yaw);
		double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
		double wishX = fx * in.forward() + rx * in.strafe();
		double wishZ = fz * in.forward() + rz * in.strafe();
		double wishLength = Math.sqrt(wishX * wishX + wishZ * wishZ);
		if (wishLength > 1.0) {
			wishX /= wishLength;
			wishZ /= wishLength;
		}
		double dx = wishX * top - m.vx;
		double dz = wishZ * top - m.vz;
		double change = Math.sqrt(dx * dx + dz * dz);
		if (change > acc) {
			dx *= acc / change;
			dz *= acc / change;
		}
		m.vx += dx;
		m.vz += dz;

		double target;
		if (spec.rocket()) {
			// Thinner air drags less, so a rocket keeps gaining climb speed on the way to space.
			double input = in.jump() ? 1.0 : in.down() ? -1.0 : 0.0;
			target = input * climb / Math.sqrt(Math.max(density, 1.0E-9));
		} else {
			// Rotors and balloons lose lift as the air thins: a ceiling near half density.
			target = in.jump() ? climb * (2.0 * density - 1.0) : in.down() ? -climb : -(1.0 - density) * climb;
		}
		double verticalChange = Math.max(acc, Math.abs(target - m.vy) * 0.25);
		m.vy += clamp(target - m.vy, -verticalChange, verticalChange);
		m.pitch = approach(m.pitch, in.forward() * 12.0F, 1.5F);
		if (env.inWater() && spec.floats() && !in.down()) {
			m.vx *= 0.9;
			m.vz *= 0.9;
			if (!in.jump()) m.vy = buoyancy(m.vy, env.waterDepth(), env.height());
		}
	}

	/** Gravity, buoyancy, and drag for modes without their own vertical control. */
	private static void vertical(DynamicVehicleSpec spec, Environment env, Motion m) {
		if (env.inWater()) {
			if (spec.floats()) {
				m.vy = buoyancy(m.vy - GRAVITY, env.waterDepth(), env.height());
			} else {
				m.vy = (m.vy - GRAVITY * 0.25) * 0.8;
			}
		} else {
			m.vy = (m.vy - GRAVITY) * 0.98;
		}
	}

	/** How deep a floating hull rides: low hulls sit shallower so they keep some freeboard. */
	static double draft(double height) {
		return Math.max(0.1, Math.min(FLOAT_DEPTH, height * 0.3));
	}

	/** Upward push proportional to hull depth (equal to gravity at the {@link #draft}), heavily damped. */
	static double buoyancy(double vy, double depth, double height) {
		return (vy + GRAVITY * Math.min(3.0, depth / draft(height))) * 0.75;
	}

	/** One tick of throttle along the heading: accelerate, brake when opposing, and roll to a stop when coasting. */
	static double drive(double speed, double throttle, double accel, double brake, double top, double reverseTop) {
		if (throttle > 0.0) {
			if (speed < 0.0) return Math.min(0.0, speed + brake);
			return speed < top ? Math.min(top, speed + accel * throttle) : Math.max(top, speed * 0.98);
		}
		if (throttle < 0.0) {
			if (speed > 0.0) return Math.max(0.0, speed - brake);
			return speed > -reverseTop ? Math.max(-reverseTop, speed + accel * throttle)
					: Math.min(-reverseTop, speed * 0.98);
		}
		double rolling = brake * 0.15;
		return Math.abs(speed) <= rolling ? 0.0 : speed - Math.signum(speed) * rolling;
	}

	private static void clampSpeed(Motion m, double horizontalLimit) {
		double horizontal = Math.sqrt(m.vx * m.vx + m.vz * m.vz);
		if (horizontal > horizontalLimit) {
			m.vx *= horizontalLimit / horizontal;
			m.vz *= horizontalLimit / horizontal;
		}
		double speed = m.speed();
		if (speed > MAX_STEP) {
			double scale = MAX_STEP / speed;
			m.vx *= scale;
			m.vy *= scale;
			m.vz *= scale;
		}
		if (!Double.isFinite(m.vx) || !Double.isFinite(m.vy) || !Double.isFinite(m.vz)) {
			m.vx = 0.0;
			m.vy = 0.0;
			m.vz = 0.0;
		}
	}

	/** Splits horizontal velocity into {speed along the heading, speed to the right}. */
	static double[] split(Motion m) {
		double yaw = Math.toRadians(m.yaw);
		double fx = -Math.sin(yaw), fz = Math.cos(yaw);
		double rx = -Math.cos(yaw), rz = -Math.sin(yaw);
		return new double[] {m.vx * fx + m.vz * fz, m.vx * rx + m.vz * rz};
	}

	static void compose(Motion m, double speed, double lateral) {
		double yaw = Math.toRadians(m.yaw);
		m.vx = -Math.sin(yaw) * speed - Math.cos(yaw) * lateral;
		m.vz = Math.cos(yaw) * speed - Math.sin(yaw) * lateral;
	}

	/** Unit vector the nose points along. */
	public static double[] forward(float yawDegrees, float pitchDegrees) {
		double yaw = Math.toRadians(yawDegrees);
		double pitch = Math.toRadians(pitchDegrees);
		return new double[] {-Math.sin(yaw) * Math.cos(pitch), -Math.sin(pitch), Math.cos(yaw) * Math.cos(pitch)};
	}

	private static double dot(Motion m, double[] v) {
		return m.vx * v[0] + m.vy * v[1] + m.vz * v[2];
	}

	static float approach(float value, float target, float step) {
		return value < target ? Math.min(target, value + step) : Math.max(target, value - step);
	}

	static float approachAngle(float value, float target, float step) {
		float difference = wrap(target - value);
		return value + (float) clamp(difference, -step, step);
	}

	static float wrap(float degrees) {
		float wrapped = degrees % 360.0F;
		if (wrapped >= 180.0F) wrapped -= 360.0F;
		if (wrapped < -180.0F) wrapped += 360.0F;
		return wrapped;
	}

	private static double square(double value) {
		return value * value;
	}

	static double clamp(double value, double minimum, double maximum) {
		return Math.max(minimum, Math.min(maximum, value));
	}
}
