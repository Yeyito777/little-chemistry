package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * One cuboid in a bone, exactly like vanilla {@code CubeListBuilder.texOffs(u,v).mirror(m).addBox(x,y,z,w,h,d,
 * new CubeDeformation(inflate))}: bone-local model pixels, box UV unwrapped from {@code (u,v)} on the shared skin.
 * {@code faceUvs} optionally replaces individual faces' box-UV rectangles.
 */
public record DynamicRigCube(
		float x, float y, float z,
		float width, float height, float depth,
		int u, int v,
		float inflate,
		boolean mirror,
		Map<DynamicRigFace, DynamicRigFaceUv> faceUvs
) {
	public static final float MAX_SIZE = 256;
	public static final float MAX_OFFSET = 512;

	public DynamicRigCube {
		if (!finite(x, y, z, width, height, depth, inflate)) {
			throw new IllegalArgumentException("Cube coordinates must be finite");
		}
		if (width < 0 || height < 0 || depth < 0 || width > MAX_SIZE || height > MAX_SIZE || depth > MAX_SIZE) {
			throw new IllegalArgumentException("Cube size " + width + "x" + height + "x" + depth
					+ " must be 0-" + (int) MAX_SIZE + " pixels per axis");
		}
		if ((width == 0 ? 1 : 0) + (height == 0 ? 1 : 0) + (depth == 0 ? 1 : 0) > 1) {
			throw new IllegalArgumentException("A cube may be flat in at most one axis");
		}
		if (Math.abs(x) > MAX_OFFSET || Math.abs(y) > MAX_OFFSET || Math.abs(z) > MAX_OFFSET) {
			throw new IllegalArgumentException("Cube origin must lie within +/-" + (int) MAX_OFFSET + " pixels of its bone");
		}
		if (inflate < -2 || inflate > 8) throw new IllegalArgumentException("Cube inflate must be between -2 and 8");
		if (u < 0 || v < 0) throw new IllegalArgumentException("Cube texture offsets cannot be negative");
		EnumMap<DynamicRigFace, DynamicRigFaceUv> copied = new EnumMap<>(DynamicRigFace.class);
		if (faceUvs != null) copied.putAll(faceUvs);
		if (copied.containsValue(null)) throw new IllegalArgumentException("Cube face UVs cannot be null");
		faceUvs = Collections.unmodifiableMap(copied);
	}

	/** Plain box-UV cube, the common case. */
	public DynamicRigCube(float x, float y, float z, float width, float height, float depth, int u, int v) {
		this(x, y, z, width, height, depth, u, v, 0, false, Map.of());
	}

	/**
	 * A bone's cubes as drawn: any cube lying flush inside a larger cube's face is grown by
	 * {@link DynamicBoxShaping#flushLifts} so it draws over that face instead of z-fighting it.
	 */
	public static List<DynamicRigCube> liftedFlush(List<DynamicRigCube> cubes) {
		if (cubes.size() < 2) return cubes;
		List<float[]> boxes = new ArrayList<>(cubes.size());
		for (DynamicRigCube cube : cubes) {
			float grow = cube.inflate;
			boxes.add(new float[] {cube.x - grow, cube.y - grow, cube.z - grow,
					cube.x + cube.width + grow, cube.y + cube.height + grow, cube.z + cube.depth + grow});
		}
		float[] lifts = DynamicBoxShaping.flushLifts(boxes);
		List<DynamicRigCube> result = null;
		for (int index = 0; index < cubes.size(); index++) {
			DynamicRigCube cube = cubes.get(index);
			if (lifts[index] == 0 || cube.inflate + lifts[index] > 8) continue;
			if (result == null) result = new ArrayList<>(cubes);
			result.set(index, new DynamicRigCube(cube.x, cube.y, cube.z, cube.width, cube.height, cube.depth, cube.u,
					cube.v, cube.inflate + lifts[index], cube.mirror, cube.faceUvs));
		}
		return result == null ? cubes : List.copyOf(result);
	}

	/** True when at least one face still samples the box-UV net, which then must fit on the skin. */
	public boolean usesBoxUv() {
		return faceUvs.size() < 6;
	}

	void requireFits(int textureWidth, int textureHeight, String where) {
		if (usesBoxUv() && (u + 2 * (depth + width) > textureWidth || v + depth + height > textureHeight)) {
			throw new IllegalArgumentException(where + " box UV at (" + u + "," + v + ") needs "
					+ fmt(2 * (depth + width)) + "x" + fmt(depth + height) + " pixels (2*(d+w) x d+h) and overflows the "
					+ textureWidth + "x" + textureHeight + " skin");
		}
		for (DynamicRigFaceUv uv : faceUvs.values()) uv.requireWithin(textureWidth, textureHeight, where);
	}

	private static String fmt(float value) {
		return value == (int) value ? Integer.toString((int) value) : Float.toString(value);
	}

	private static boolean finite(float... values) {
		for (float value : values) if (!Float.isFinite(value)) return false;
		return true;
	}
}
