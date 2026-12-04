package com.yeyito.littlechemistry.behavior;

/**
 * Invoked every server tick for a native vehicle ({@code DynamicEntityMovement.VEHICLE}), driven or parked, after the
 * built-in handling. Customise power, fuel, abilities, and weapons through the context; keep per-vehicle state in
 * {@link DynamicVehicleContext#state()}, which is saved with the vehicle.
 */
public interface VehicleBehavior extends DynamicBehavior {
	void vehicleTick(DynamicVehicleContext vehicle);
}
