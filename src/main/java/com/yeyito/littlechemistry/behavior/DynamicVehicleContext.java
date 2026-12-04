package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicVehicleEntity;
import com.yeyito.littlechemistry.content.DynamicVehicleSpec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Server-side view of one native vehicle for {@link VehicleBehavior}. The pilot's client runs the movement from the
 * vehicle's {@link DynamicVehicleSpec}; this context steers it indirectly through {@link #setPower}, {@link #push}, and
 * energy, which reach the pilot within a tick.
 */
public final class DynamicVehicleContext {
	private final ServerLevel level;
	private final DynamicVehicleEntity vehicle;
	private final DynamicContentDefinition definition;

	public DynamicVehicleContext(ServerLevel level, DynamicVehicleEntity vehicle, DynamicContentDefinition definition) {
		this.level = level;
		this.vehicle = vehicle;
		this.definition = definition;
	}

	public ServerLevel level() { return level; }
	public DynamicVehicleEntity entity() { return vehicle; }
	public DynamicContentDefinition definition() { return definition; }
	public DynamicVehicleSpec spec() { return vehicle.spec(); }
	/** Saved with the vehicle and kept on its item when it is broken and placed again. */
	public DynamicEntityState state() { return vehicle.dynamicState(); }

	/** The driver, or null when parked or ridden only by passengers. */
	public @Nullable ServerPlayer pilot() { return vehicle.pilot(); }
	public List<Entity> passengers() { return vehicle.getPassengers(); }

	/** What the pilot holds this tick; {@link VehicleInput#NONE} without a pilot. */
	public VehicleInput input() { return vehicle.input(); }
	public VehicleInput previousInput() { return vehicle.previousInput(); }
	public boolean action1Pressed() { return input().action1() && !previousInput().action1(); }
	public boolean action2Pressed() { return input().action2() && !previousInput().action2(); }
	public boolean jumpPressed() { return input().jump() && !previousInput().jump(); }
	/** Plane throttle 0..1 as the pilot set it with W/S. */
	public float throttle() { return vehicle.throttle(); }

	/** Movement over the last tick in blocks per tick. */
	public Vec3 velocity() { return vehicle.observedVelocity(); }
	/** Speed in blocks per second. */
	public double speed() { return vehicle.observedVelocity().length() * 20.0; }
	public boolean onGround() { return vehicle.onGround(); }
	public boolean inWater() { return vehicle.isInWater(); }

	/** Engine energy (fuel); 0 capacity when the spec has no fuel. */
	public double energy() { return vehicle.energy(); }
	public double capacity() { return vehicle.energyCapacity(); }
	public void setEnergy(double value) { vehicle.setEnergy(value); }

	/** Spends {@code amount} energy if that much is left; vehicles without fuel always succeed. */
	public boolean useEnergy(double amount) {
		if (vehicle.energyCapacity() <= 0.0) return true;
		if (vehicle.energy() < amount) return false;
		vehicle.setEnergy(vehicle.energy() - amount);
		return true;
	}

	/** Multiplies thrust and top speed, 0..8 (1 = as specified, 0 = engine off, 2 = afterburner). Persists. */
	public float power() { return vehicle.power(); }
	public void setPower(float value) { vehicle.setPower(value); }

	/** Adds {@code velocity} (blocks per tick) to the vehicle at once: boosts, recoil, bounce pads. */
	public void push(Vec3 velocity) { vehicle.pushVehicle(velocity); }

	/** Short status line shown above the riders' hotbar (at most 64 characters); empty hides it. Persists. */
	public void hud(String text) { vehicle.setHud(text); }
}
