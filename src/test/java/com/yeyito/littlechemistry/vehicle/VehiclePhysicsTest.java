package com.yeyito.littlechemistry.vehicle;

import com.yeyito.littlechemistry.behavior.VehicleInput;
import com.yeyito.littlechemistry.content.DynamicVehicleMode;
import com.yeyito.littlechemistry.content.DynamicVehicleSeat;
import com.yeyito.littlechemistry.content.DynamicVehicleSpec;
import com.yeyito.littlechemistry.space.SpaceAltitude;
import net.minecraft.world.entity.player.Input;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VehiclePhysicsTest {
	private static final VehicleInput FORWARD = new VehicleInput(1.0F, 0.0F, false, false, false, false);
	private static final VehicleInput BACK = new VehicleInput(-1.0F, 0.0F, false, false, false, false);
	private static final VehicleInput FORWARD_RIGHT = new VehicleInput(1.0F, 1.0F, false, false, false, false);
	private static final VehicleInput JUMP = new VehicleInput(0.0F, 0.0F, true, false, false, false);
	private static final VehicleInput DOWN = new VehicleInput(0.0F, 0.0F, false, true, false, false);
	private static final double SEA = 62.0;

	/** A tiny world: flat ground at y=0, or a sea whose surface is at {@link #SEA} over a deep floor. */
	private static final class World {
		final DynamicVehicleSpec spec;
		final VehiclePhysics.Motion motion = new VehiclePhysics.Motion();
		final boolean sea;
		final double height;
		double x;
		double y;
		double z;
		boolean onGround;

		World(DynamicVehicleSpec spec, boolean sea, double startY) {
			this.spec = spec;
			this.sea = sea;
			this.height = 1.0;
			this.y = startY;
			this.onGround = !sea && startY <= 0.0;
		}

		void tick(VehicleInput input, double power, float lookYaw, float lookPitch) {
			double depth = sea ? Math.max(0.0, SEA - y) : 0.0;
			double limit = y > SpaceAltitude.ATMOSPHERE_START_Y ? VehiclePhysics.MAX_STEP : 7.0;
			VehiclePhysics.step(spec, input, power, new VehiclePhysics.Environment(onGround, depth, height,
					SpaceAltitude.airDensity(y), limit), motion, lookYaw, lookPitch, true);
			x += motion.vx;
			z += motion.vz;
			y += motion.vy;
			double floor = sea ? 0.0 : 0.0;
			if (y <= floor) {
				y = floor;
				if (motion.vy < 0.0) motion.vy = 0.0;
				onGround = true;
			} else {
				onGround = false;
			}
		}

		void run(int ticks, VehicleInput input) {
			for (int i = 0; i < ticks; i++) tick(input, 1.0, motion.yaw, motion.pitch);
		}

		double horizontalSpeedPerSecond() {
			return Math.sqrt(motion.vx * motion.vx + motion.vz * motion.vz) * 20.0;
		}
	}

	@Test
	void carReachesTopSpeedButNotBeyondAndBrakesToAStop() {
		World car = new World(DynamicVehicleSpec.ground(12.0, 6.0, 90.0), false, 0.0);
		car.run(200, FORWARD);
		assertEquals(12.0, car.horizontalSpeedPerSecond(), 0.05);
		assertTrue(car.z > 0.0, "yaw 0 drives toward +z");
		car.run(20, BACK);
		assertEquals(0.0, car.horizontalSpeedPerSecond(), 1.0E-9, "brakes at twice the acceleration");
	}

	@Test
	void carSteersRightOnlyWhileRolling() {
		World parked = new World(DynamicVehicleSpec.ground(12.0, 6.0, 90.0), false, 0.0);
		parked.run(20, new VehicleInput(0.0F, 1.0F, false, false, false, false));
		assertEquals(0.0F, parked.motion.yaw, 1.0E-6);

		World moving = new World(DynamicVehicleSpec.ground(12.0, 6.0, 90.0), false, 0.0);
		moving.run(60, FORWARD);
		moving.run(20, FORWARD_RIGHT);
		assertTrue(moving.motion.yaw > 60.0F, "full lock for a second turns most of turnRate: " + moving.motion.yaw);
	}

	@Test
	void gripRemovesSidewaysSliding() {
		World car = new World(DynamicVehicleSpec.ground(12.0, 6.0, 90.0).withGrip(1.0), false, 0.0);
		car.motion.vx = 0.5;
		car.run(1, VehicleInput.NONE);
		assertEquals(0.0, car.motion.vx, 1.0E-9);
	}

	@Test
	void reverseIsSlowerThanForward() {
		World car = new World(DynamicVehicleSpec.ground(12.0, 6.0, 90.0), false, 0.0);
		car.run(200, BACK);
		assertEquals(12.0 * 0.35, car.horizontalSpeedPerSecond(), 0.05);
		assertTrue(car.z < 0.0);
	}

	@Test
	void boatSettlesAtItsWaterline() {
		World boat = new World(DynamicVehicleSpec.boat(8.0, 4.0, 60.0), true, SEA + 2.0);
		boat.run(200, VehicleInput.NONE);
		assertEquals(SEA - VehiclePhysics.FLOAT_DEPTH, boat.y, 0.02);
		assertEquals(0.0, boat.motion.vy, 0.01);
	}

	@Test
	void boatTurnsInPlace() {
		World boat = new World(DynamicVehicleSpec.boat(8.0, 4.0, 60.0), true, SEA - 0.4);
		boat.run(20, new VehicleInput(0.0F, -1.0F, false, false, false, false));
		assertEquals(-60.0F * 0.4F, boat.motion.yaw, 0.01F);
	}

	@Test
	void groundVehiclesSinkUnlessTheyFloat() {
		World car = new World(DynamicVehicleSpec.ground(12.0, 6.0, 90.0), true, SEA - 0.2);
		car.run(100, VehicleInput.NONE);
		assertTrue(car.y < SEA - 3.0, "a car sinks: " + car.y);
		World amphibious = new World(DynamicVehicleSpec.ground(12.0, 6.0, 90.0).withFloats(true), true, SEA - 0.2);
		amphibious.run(100, VehicleInput.NONE);
		assertEquals(SEA - VehiclePhysics.FLOAT_DEPTH, amphibious.y, 0.05);
	}

	@Test
	void submarineDivesHoldsDepthAndSurfaces() {
		World sub = new World(DynamicVehicleSpec.submarine(6.0, 3.0, 45.0, 3.0), true, SEA - 0.4);
		sub.run(60, DOWN);
		double dived = sub.y;
		assertTrue(dived < SEA - 5.0, "three seconds of diving at 3 b/s: " + dived);
		sub.run(100, VehicleInput.NONE);
		assertEquals(dived, sub.y, 0.6, "holds depth with no input after a short coast");
		double settled = sub.y;
		sub.run(100, VehicleInput.NONE);
		assertEquals(settled, sub.y, 1.0E-6);
		sub.run(200, JUMP);
		sub.run(100, VehicleInput.NONE);
		assertEquals(SEA - VehiclePhysics.FLOAT_DEPTH, sub.y, 0.05, "back at the surface");
	}

	@Test
	void planeTakesOffClimbsAndCruisesNearTopSpeed() {
		DynamicVehicleSpec spec = DynamicVehicleSpec.plane(40.0, 12.0, 90.0, 14.0);
		World plane = new World(spec, false, 0.0);
		// Throttle up and roll; the pilot looks 15 degrees up.
		for (int i = 0; i < 200; i++) plane.tick(FORWARD, 1.0, 0.0F, -15.0F);
		assertTrue(plane.y > 5.0, "airborne after ten seconds: y=" + plane.y);
		assertEquals(1.0F, plane.motion.throttle, 1.0E-6);
		for (int i = 0; i < 600; i++) plane.tick(VehicleInput.NONE, 1.0, 0.0F, 0.0F);
		assertEquals(40.0, plane.motion.speed() * 20.0, 2.0, "level cruise at full throttle");
		double cruiseY = plane.y;
		for (int i = 0; i < 100; i++) plane.tick(VehicleInput.NONE, 1.0, 0.0F, 0.0F);
		assertEquals(cruiseY, plane.y, 3.0, "holds altitude in level flight");
	}

	@Test
	void planeStaysDownBelowStallSpeedAndGlidesWhenUnpowered() {
		DynamicVehicleSpec spec = DynamicVehicleSpec.plane(40.0, 12.0, 90.0, 14.0);
		World plane = new World(spec, false, 100.0);
		plane.motion.vz = 1.5;
		for (int i = 0; i < 200; i++) plane.tick(VehicleInput.NONE, 0.0, 0.0F, 0.0F);
		assertTrue(plane.y < 100.0, "unpowered planes come down");
		assertTrue(plane.z > 30.0, "but glide forward: z=" + plane.z);
	}

	@Test
	void planeFollowsThePilotsView() {
		World plane = new World(DynamicVehicleSpec.plane(40.0, 12.0, 90.0, 14.0), false, 100.0);
		plane.motion.vz = 2.0;
		for (int i = 0; i < 40; i++) plane.tick(VehicleInput.NONE, 1.0, 90.0F, 0.0F);
		assertEquals(90.0F, plane.motion.yaw, 0.5F);
	}

	@Test
	void hoverClimbsHoldsAndDescends() {
		World heli = new World(DynamicVehicleSpec.hover(10.0, 8.0, 120.0, 4.0), false, 0.0);
		heli.run(100, JUMP);
		assertEquals(4.0 * 5.0, heli.y, 1.5, "five seconds at 4 b/s");
		double held = heli.y;
		heli.run(60, VehicleInput.NONE);
		assertEquals(held, heli.y, 1.0, "stops climbing after a short coast");
		heli.run(60, DOWN);
		assertTrue(heli.y < held - 8.0);
	}

	@Test
	void hoverWithoutPowerSettlesSlowly() {
		World heli = new World(DynamicVehicleSpec.hover(10.0, 8.0, 120.0, 4.0), false, 50.0);
		for (int i = 0; i < 40; i++) heli.tick(JUMP, 0.0, 0.0F, 0.0F);
		assertTrue(heli.y < 50.0);
		assertTrue(heli.motion.vy > -0.5, "descends gently: " + heli.motion.vy);
	}

	@Test
	void rocketHoverReachesSpaceAndRotorsHaveACeiling() {
		World rocket = new World(DynamicVehicleSpec.hover(10.0, 8.0, 120.0, 100.0).withRocket(true), false, 0.0);
		int ticks = 0;
		while (rocket.y < SpaceAltitude.SPACE_Y && ticks < 24_000) {
			rocket.tick(JUMP, 1.0, 0.0F, 0.0F);
			ticks++;
		}
		assertTrue(rocket.y >= SpaceAltitude.SPACE_Y, "a 100 b/s rocket reaches space within 20 minutes");
		assertTrue(ticks < 7_200, "in about six minutes or less: " + ticks + " ticks");

		World rotor = new World(DynamicVehicleSpec.hover(10.0, 8.0, 120.0, 100.0), false, 0.0);
		for (int i = 0; i < 12_000; i++) rotor.tick(JUMP, 1.0, 0.0F, 0.0F);
		double ceiling = SpaceAltitude.ATMOSPHERE_START_Y + SpaceAltitude.DRAG_SCALE_HEIGHT * Math.log(2.0);
		assertEquals(ceiling, rotor.y, 50.0, "rotors stall where the air is half as thick");
	}

	@Test
	void horizontalSpeedIsCappedBelowTheBuildTop() {
		World car = new World(DynamicVehicleSpec.ground(5_000.0, 5_000.0, 90.0), false, 0.0);
		car.run(40, FORWARD);
		assertEquals(7.0 * 20.0, car.horizontalSpeedPerSecond(), 1.0E-6);
	}

	@Test
	void demandFollowsTheControls() {
		DynamicVehicleSpec plane = DynamicVehicleSpec.plane(40.0, 12.0, 90.0, 14.0);
		assertEquals(0.4, VehiclePhysics.demand(plane, VehicleInput.NONE, 0.4F, true), 1.0E-6);
		DynamicVehicleSpec car = DynamicVehicleSpec.ground(12.0, 6.0, 90.0);
		assertEquals(0.0, VehiclePhysics.demand(car, VehicleInput.NONE, 0.0F, false));
		assertEquals(1.0, VehiclePhysics.demand(car, FORWARD, 0.0F, false));
		DynamicVehicleSpec heli = DynamicVehicleSpec.hover(10.0, 8.0, 120.0, 4.0);
		assertEquals(0.5, VehiclePhysics.demand(heli, VehicleInput.NONE, 0.0F, true));
	}

	@Test
	void inputMapsKeysToAxes() {
		VehicleInput input = VehicleInput.of(new Input(true, false, false, true, true, false, true), true, false);
		assertEquals(1.0F, input.forward());
		assertEquals(1.0F, input.strafe(), "D steers right");
		assertTrue(input.jump());
		assertTrue(input.down(), "Sprint descends");
		assertTrue(input.action1());
	}

	@Test
	void specValidatesModeSpecificNumbers() {
		assertThrows(IllegalArgumentException.class, () -> DynamicVehicleSpec.plane(40.0, 12.0, 90.0, 40.0));
		assertThrows(IllegalArgumentException.class, () -> DynamicVehicleSpec.hover(10.0, 8.0, 120.0, 0.0));
		assertThrows(IllegalArgumentException.class, () -> DynamicVehicleSpec.ground(12.0, 6.0, 90.0)
				.withSeats(new DynamicVehicleSeat(0, 0, 0), new DynamicVehicleSeat(0, 0, 0),
						new DynamicVehicleSeat(0, 0, 0), new DynamicVehicleSeat(0, 0, 0),
						new DynamicVehicleSeat(0, 0, 0), new DynamicVehicleSeat(0, 0, 0),
						new DynamicVehicleSeat(0, 0, 0), new DynamicVehicleSeat(0, 0, 0),
						new DynamicVehicleSeat(0, 0, 0)));
		assertThrows(IllegalArgumentException.class, () -> new DynamicVehicleSeat(9.0, 0.0, 0.0));
		DynamicVehicleSpec boat = DynamicVehicleSpec.boat(8.0, 4.0, 60.0)
				.withSeats(new DynamicVehicleSeat(0.0, 0.3, 0.5), new DynamicVehicleSeat(0.0, 0.3, -0.5))
				.withFuel(100.0, 1.0, Map.of("minecraft:coal", 25.0))
				.withStepHeight(0.5F);
		assertEquals(DynamicVehicleMode.BOAT, boat.mode());
		assertEquals(2, boat.seats().size());
		assertEquals(25.0, boat.fuel().items().values().iterator().next());
		assertEquals(0.5F, boat.stepHeight());
		assertThrows(IllegalArgumentException.class, () -> boat.withFuel(10.0, 20.0, Map.of()));
	}
}
