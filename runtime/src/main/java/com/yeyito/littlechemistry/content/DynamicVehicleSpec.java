package com.yeyito.littlechemistry.content;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Declarative handling of a native vehicle. Speeds are blocks per second, acceleration blocks per second squared,
 * turn rate degrees per second. The pilot's client runs the physics from these numbers, so movement is smooth for the
 * driver; the server-side {@code VehicleBehavior} only adjusts power, impulses, fuel, and abilities.
 *
 * <p>Start from a mode factory and refine with the {@code with...} methods, e.g.
 * {@code DynamicVehicleSpec.plane(40, 12, 90, 14).withSeats(new DynamicVehicleSeat(0, 0.5, 0.4))}.</p>
 */
public record DynamicVehicleSpec(
		DynamicVehicleMode mode,
		double topSpeed,
		double acceleration,
		double turnRate,
		double climbRate,
		double stallSpeed,
		float stepHeight,
		double grip,
		boolean floats,
		boolean rocket,
		List<DynamicVehicleSeat> seats,
		@Nullable DynamicVehicleFuel fuel
) {
	/** Highest speed the physics allows in any direction; vertical climbs to space need hundreds of blocks per tick. */
	public static final double MAX_SPEED = 5_000.0;
	private static final List<DynamicVehicleSeat> PILOT_ONLY = List.of(new DynamicVehicleSeat(0.0, 0.4, 0.0));

	public DynamicVehicleSpec {
		if (mode == null) throw new IllegalArgumentException("Vehicle mode is required");
		requireRange(topSpeed, 0.5, MAX_SPEED, "topSpeed");
		requireRange(acceleration, 0.1, MAX_SPEED, "acceleration");
		requireRange(turnRate, 1.0, 720.0, "turnRate");
		requireRange(climbRate, 0.0, MAX_SPEED, "climbRate");
		requireRange(grip, 0.0, 1.0, "grip");
		if (!Float.isFinite(stepHeight) || stepHeight < 0.0F || stepHeight > 3.0F) {
			throw new IllegalArgumentException("stepHeight must be between 0 and 3");
		}
		if ((mode == DynamicVehicleMode.SUBMARINE || mode == DynamicVehicleMode.HOVER) && climbRate <= 0.0) {
			throw new IllegalArgumentException(mode.serializedName() + " vehicles need a positive climbRate");
		}
		if (mode == DynamicVehicleMode.PLANE) {
			if (!Double.isFinite(stallSpeed) || stallSpeed <= 0.0 || stallSpeed >= topSpeed) {
				throw new IllegalArgumentException("Planes need a stallSpeed above 0 and below topSpeed");
			}
		} else if (stallSpeed != 0.0) {
			throw new IllegalArgumentException("Only planes have a stallSpeed");
		}
		seats = List.copyOf(seats == null || seats.isEmpty() ? PILOT_ONLY : seats);
		if (seats.size() > 8) throw new IllegalArgumentException("Vehicles have at most 8 seats");
	}

	public static DynamicVehicleSpec ground(double topSpeed, double acceleration, double turnRate) {
		return of(DynamicVehicleMode.GROUND, topSpeed, acceleration, turnRate, 0.0, 0.0, 0.85);
	}

	public static DynamicVehicleSpec boat(double topSpeed, double acceleration, double turnRate) {
		return of(DynamicVehicleMode.BOAT, topSpeed, acceleration, turnRate, 0.0, 0.0, 0.3);
	}

	public static DynamicVehicleSpec submarine(double topSpeed, double acceleration, double turnRate,
			double climbRate) {
		return of(DynamicVehicleMode.SUBMARINE, topSpeed, acceleration, turnRate, climbRate, 0.0, 0.3);
	}

	/** {@code stallSpeed}: airspeed at which the wings carry the full weight; take-off needs a bit more. */
	public static DynamicVehicleSpec plane(double topSpeed, double acceleration, double turnRate, double stallSpeed) {
		return of(DynamicVehicleMode.PLANE, topSpeed, acceleration, turnRate, 0.0, stallSpeed, 0.9);
	}

	public static DynamicVehicleSpec hover(double topSpeed, double acceleration, double turnRate, double climbRate) {
		return of(DynamicVehicleMode.HOVER, topSpeed, acceleration, turnRate, climbRate, 0.0, 0.5);
	}

	private static DynamicVehicleSpec of(DynamicVehicleMode mode, double topSpeed, double acceleration,
			double turnRate, double climbRate, double stallSpeed, double grip) {
		return new DynamicVehicleSpec(mode, topSpeed, acceleration, turnRate, climbRate, stallSpeed,
				mode.defaultStepHeight(), grip, mode.defaultFloats(), false, PILOT_ONLY, null);
	}

	/** First seat is the pilot's; the vehicle carries one rider per seat. */
	public DynamicVehicleSpec withSeats(DynamicVehicleSeat... value) {
		return new DynamicVehicleSpec(mode, topSpeed, acceleration, turnRate, climbRate, stallSpeed, stepHeight, grip,
				floats, rocket, List.of(value), fuel);
	}

	public DynamicVehicleSpec withStepHeight(float value) {
		return new DynamicVehicleSpec(mode, topSpeed, acceleration, turnRate, climbRate, stallSpeed, value, grip,
				floats, rocket, seats, fuel);
	}

	/** 0..1: how much sideways sliding is removed each tick (tyre grip, keel). */
	public DynamicVehicleSpec withGrip(double value) {
		return new DynamicVehicleSpec(mode, topSpeed, acceleration, turnRate, climbRate, stallSpeed, stepHeight, value,
				floats, rocket, seats, fuel);
	}

	/** Whether it rides the water surface; ground vehicles sink by default, everything else floats. */
	public DynamicVehicleSpec withFloats(boolean value) {
		return new DynamicVehicleSpec(mode, topSpeed, acceleration, turnRate, climbRate, stallSpeed, stepHeight, grip,
				value, rocket, seats, fuel);
	}

	/**
	 * Rocket engines push without air: thrust and climb keep working as the air thins above y=320, so the vehicle can
	 * reach space (y=1,000,000). Air-breathing engines and wings fade with the air instead.
	 */
	public DynamicVehicleSpec withRocket(boolean value) {
		return new DynamicVehicleSpec(mode, topSpeed, acceleration, turnRate, climbRate, stallSpeed, stepHeight, grip,
				floats, value, seats, fuel);
	}

	/** {@code items}: item id to energy added per item used on the vehicle, e.g. {@code Map.of("minecraft:coal", 40.0)}. */
	public DynamicVehicleSpec withFuel(double capacity, double burnPerSecond, Map<String, Double> items) {
		return new DynamicVehicleSpec(mode, topSpeed, acceleration, turnRate, climbRate, stallSpeed, stepHeight, grip,
				floats, rocket, seats, DynamicVehicleFuel.of(capacity, burnPerSecond, items));
	}

	private static void requireRange(double value, double minimum, double maximum, String name) {
		if (!Double.isFinite(value) || value < minimum || value > maximum) {
			throw new IllegalArgumentException(name + " must be between " + minimum + " and " + maximum);
		}
	}
}
