package com.yeyito.littlechemistry.content;

import net.minecraft.core.Direction;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * One cuboid in an AI-authored custom block model, in Minecraft's model space (0-16 is the block's own cell; like vanilla,
 * elements may reach -16..32 into the neighbouring cells), optionally rotated like a vanilla element. Collision always
 * uses the unrotated from/to box.
 */
public record DynamicBlockModelElement(
		float fromX, float fromY, float fromZ,
		float toX, float toY, float toZ,
		boolean collision,
		Map<Direction, DynamicBlockModelFace> faces,
		DynamicBlockElementRotation rotation
) {
	/** Vanilla's element limits: one block of overhang on every side of the block's own 0-16 cell. */
	public static final float MIN_COORDINATE = -16.0F;
	public static final float MAX_COORDINATE = 32.0F;

	public DynamicBlockModelElement {
		if (!coordinate(fromX) || !coordinate(fromY) || !coordinate(fromZ)
				|| !coordinate(toX) || !coordinate(toY) || !coordinate(toZ)
				|| fromX >= toX || fromY >= toY || fromZ >= toZ) {
			throw new IllegalArgumentException("Custom block element bounds must be ordered coordinates between "
					+ (int) MIN_COORDINATE + " and " + (int) MAX_COORDINATE + " (0-16 is the block's own cell)");
		}
		if (faces == null || faces.isEmpty()) {
			throw new IllegalArgumentException("Custom block elements require at least one rendered face");
		}
		EnumMap<Direction, DynamicBlockModelFace> copied = new EnumMap<>(Direction.class);
		copied.putAll(faces);
		if (copied.containsValue(null)) throw new IllegalArgumentException("Custom block element faces cannot be null");
		faces = Collections.unmodifiableMap(copied);
		if (rotation != null && rotation.isIdentity()) rotation = null;
	}

	public DynamicBlockModelElement(float fromX, float fromY, float fromZ, float toX, float toY, float toZ,
			boolean collision, Map<Direction, DynamicBlockModelFace> faces) {
		this(fromX, fromY, fromZ, toX, toY, toZ, collision, faces, null);
	}

	public DynamicBlockModelElement rotated(DynamicBlockElementRotation value) {
		return new DynamicBlockModelElement(fromX, fromY, fromZ, toX, toY, toZ, collision, faces, value);
	}

	/** True when part of the element lies outside the block's own 0-16 cell. */
	public boolean overhangs() {
		return fromX < 0 || fromY < 0 || fromZ < 0 || toX > 16 || toY > 16 || toZ > 16
				|| rotation != null && !insideCellWhenRotated();
	}

	/** A rotated element stays inside when all eight rotated corners do (with a hair of float tolerance). */
	private boolean insideCellWhenRotated() {
		org.joml.Matrix4f transform = rotation.transform();
		org.joml.Vector3f corner = new org.joml.Vector3f();
		for (int index = 0; index < 8; index++) {
			corner.set((index & 1) == 0 ? fromX : toX, (index & 2) == 0 ? fromY : toY, (index & 4) == 0 ? fromZ : toZ)
					.div(16.0F);
			transform.transformPosition(corner);
			if (corner.x < -1.0E-4F || corner.y < -1.0E-4F || corner.z < -1.0E-4F
					|| corner.x > 1.0001F || corner.y > 1.0001F || corner.z > 1.0001F) return false;
		}
		return true;
	}

	private static boolean coordinate(float value) {
		return Float.isFinite(value) && value >= MIN_COORDINATE && value <= MAX_COORDINATE;
	}
}
