package com.yeyito.littlechemistry.content;

import java.util.List;

/**
 * One vanilla-style model part: {@code PartPose.offsetAndRotation(pivot, rotation)} under {@code parent} (null for the
 * model root, or a humanoid anchor such as {@code body} in armor). Rotation is degrees, applied Z*Y*X like vanilla.
 */
public record DynamicRigBone(
		String id,
		String parent,
		float pivotX, float pivotY, float pivotZ,
		float rotationX, float rotationY, float rotationZ,
		List<DynamicRigCube> cubes
) {
	public DynamicRigBone {
		if (id == null || !id.matches("[a-z][a-z0-9_]{0,31}")) {
			throw new IllegalArgumentException("Bone ID '" + id + "' must be 1-32 lowercase letters, digits or underscores");
		}
		if (parent != null && !parent.matches("[a-z][a-z0-9_]{0,31}")) {
			throw new IllegalArgumentException("Bone '" + id + "' has an invalid parent ID");
		}
		if (id.equals(parent)) throw new IllegalArgumentException("Bone '" + id + "' cannot be its own parent");
		float[] values = {pivotX, pivotY, pivotZ, rotationX, rotationY, rotationZ};
		for (float value : values) if (!Float.isFinite(value)) throw new IllegalArgumentException("Bone '" + id + "' pose must be finite");
		if (Math.abs(pivotX) > DynamicRigCube.MAX_OFFSET || Math.abs(pivotY) > DynamicRigCube.MAX_OFFSET
				|| Math.abs(pivotZ) > DynamicRigCube.MAX_OFFSET) {
			throw new IllegalArgumentException("Bone '" + id + "' pivot must lie within +/-512 pixels of its parent");
		}
		if (Math.abs(rotationX) > 360 || Math.abs(rotationY) > 360 || Math.abs(rotationZ) > 360) {
			throw new IllegalArgumentException("Bone '" + id + "' rotation is degrees within +/-360");
		}
		cubes = List.copyOf(cubes == null ? List.of() : cubes);
	}
}
