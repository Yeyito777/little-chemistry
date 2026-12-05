package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.content.DynamicVehicleSeat;
import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.List;

/**
 * A rideable creature (not a vehicle: it keeps its AI, health, and death while unridden). Right-click mounts it (an
 * adult; with {@code saddle}, only after a saddle is used on it, which it drops on death; with {@code ownerOnly}, only
 * its tamed owner may steer). The first rider steers: W/S forward and back, A/D strafe, the view turns it, Jump jumps
 * {@code jump} blocks high on land (flyers: climbs; swimmers: rises), Sprint gallops at {@code sprintMultiplier}.
 * {@code fly} lets it fly while ridden (look down to dive, release Jump to glide down); {@code swim} lets it swim along
 * the rider's view in water. With {@code stamina} > 0 (seconds), galloping and climbing drain it and resting refills
 * it; when it runs out the mount can only walk and glide until it recovers. Seats are like vehicle seats (blocks from
 * its bottom center, +x right, +y up, +z forward); more seats carry passengers. Speeds are blocks per second.
 */
public record DynamicMountSpec(boolean saddle, boolean ownerOnly, List<DynamicVehicleSeat> seats, double speed,
		double jump, boolean fly, boolean swim, double stamina, double sprintMultiplier) {
	public DynamicMountSpec {
		seats = List.copyOf(seats == null ? List.of() : seats);
		if (seats.isEmpty() || seats.size() > 8) ValidationProblems.report("Mounts need 1-8 seats");
		if (!Double.isFinite(speed) || speed < 0.5 || speed > 40.0) ValidationProblems.report("Mount speed must be 0.5-40 blocks/s");
		if (!Double.isFinite(jump) || jump < 0.0 || jump > 12.0) ValidationProblems.report("Mount jump must be 0-12 blocks");
		if (!Double.isFinite(stamina) || stamina < 0.0 || stamina > 600.0) ValidationProblems.report("Mount stamina must be 0-600 s");
		if (!Double.isFinite(sprintMultiplier) || sprintMultiplier < 1.0 || sprintMultiplier > 4.0) {
			ValidationProblems.report("Mount sprintMultiplier must be 1-4");
		}
	}

	/** One seat at {@code seatHeight}, no saddle, walking at {@code speed} blocks/s, jumping {@code jump} blocks. */
	public static DynamicMountSpec of(double seatHeight, double speed, double jump) {
		return new DynamicMountSpec(false, false, List.of(new DynamicVehicleSeat(0.0, seatHeight, 0.0)), speed, jump,
				false, false, 0.0, 1.5);
	}

	public DynamicMountSpec withSaddle(boolean required) {
		return new DynamicMountSpec(required, ownerOnly, seats, speed, jump, fly, swim, stamina, sprintMultiplier);
	}

	public DynamicMountSpec withOwnerOnly(boolean value) {
		return new DynamicMountSpec(saddle, value, seats, speed, jump, fly, swim, stamina, sprintMultiplier);
	}

	public DynamicMountSpec withSeats(DynamicVehicleSeat... value) {
		return new DynamicMountSpec(saddle, ownerOnly, List.of(value), speed, jump, fly, swim, stamina, sprintMultiplier);
	}

	public DynamicMountSpec withFlight(boolean flies) {
		return new DynamicMountSpec(saddle, ownerOnly, seats, speed, jump, flies, swim, stamina, sprintMultiplier);
	}

	public DynamicMountSpec withSwimming(boolean swims) {
		return new DynamicMountSpec(saddle, ownerOnly, seats, speed, jump, fly, swims, stamina, sprintMultiplier);
	}

	public DynamicMountSpec withStamina(double seconds, double sprint) {
		return new DynamicMountSpec(saddle, ownerOnly, seats, speed, jump, fly, swim, seconds, sprint);
	}
}
