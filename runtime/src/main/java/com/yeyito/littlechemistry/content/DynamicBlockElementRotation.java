package com.yeyito.littlechemistry.content;

import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * Vanilla 26.3 block-element rotation: Euler degrees applied X then Y then Z about {@code origin} (0-16 model space),
 * any angle. {@code rescale} stretches the rotated faces back to the block grid like vanilla's {@code rescale}.
 */
public record DynamicBlockElementRotation(float originX, float originY, float originZ,
		float x, float y, float z, boolean rescale) {
	public DynamicBlockElementRotation {
		float[] values = {originX, originY, originZ, x, y, z};
		for (float value : values) {
			if (!Float.isFinite(value)) throw new IllegalArgumentException("Element rotation values must be finite");
		}
		if (originX < -16 || originX > 32 || originY < -16 || originY > 32 || originZ < -16 || originZ > 32) {
			throw new IllegalArgumentException("Element rotation origin must be within -16..32");
		}
		if (Math.abs(x) > 180 || Math.abs(y) > 180 || Math.abs(z) > 180) {
			throw new IllegalArgumentException("Element rotation angles are degrees within +/-180");
		}
	}

	/** No angle at all: the element is drawn exactly as unrotated (the element drops such a rotation). */
	public boolean isIdentity() {
		return x == 0 && y == 0 && z == 0;
	}

	/** Single-axis convenience, e.g. {@code axis('y', 45)} about the block centre. */
	public static DynamicBlockElementRotation axis(char axis, float degrees) {
		return switch (Character.toLowerCase(axis)) {
			case 'x' -> new DynamicBlockElementRotation(8, 8, 8, degrees, 0, 0, false);
			case 'y' -> new DynamicBlockElementRotation(8, 8, 8, 0, degrees, 0, false);
			case 'z' -> new DynamicBlockElementRotation(8, 8, 8, 0, 0, degrees, false);
			default -> throw new IllegalArgumentException("Rotation axis must be x, y or z");
		};
	}

	/** Model-to-model transform in block units (0-1), matching vanilla's FaceBakery element rotation. */
	public Matrix4f transform() {
		Matrix4f rotation = new Matrix4f().rotationZYX((float) Math.toRadians(z), (float) Math.toRadians(y),
				(float) Math.toRadians(x));
		if (rescale) {
			Vector3f scratch = new Vector3f();
			rotation.scale(rescaleFactor(rotation, 1, 0, 0, scratch), rescaleFactor(rotation, 0, 1, 0, scratch),
					rescaleFactor(rotation, 0, 0, 1, scratch));
		}
		return new Matrix4f().translate(originX / 16, originY / 16, originZ / 16).mul(rotation)
				.translate(-originX / 16, -originY / 16, -originZ / 16);
	}

	private static float rescaleFactor(Matrix4f rotation, float x, float y, float z, Vector3f scratch) {
		rotation.transformDirection(scratch.set(x, y, z));
		return 1.0F / Math.max(Math.max(Math.abs(scratch.x), Math.abs(scratch.y)), Math.abs(scratch.z));
	}
}
