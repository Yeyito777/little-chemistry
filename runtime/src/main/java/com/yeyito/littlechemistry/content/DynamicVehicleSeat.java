package com.yeyito.littlechemistry.content;

/**
 * A seat in blocks from the vehicle's bottom center, in the vehicle's own frame: +x right, +y up, +z forward. The
 * rider's hips sit at this point.
 */
public record DynamicVehicleSeat(double x, double y, double z) {
	public DynamicVehicleSeat {
		if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
				|| Math.abs(x) > 8.0 || y < -2.0 || y > 8.0 || Math.abs(z) > 8.0) {
			throw new IllegalArgumentException("Vehicle seats must lie within 8 blocks of the vehicle");
		}
	}
}
