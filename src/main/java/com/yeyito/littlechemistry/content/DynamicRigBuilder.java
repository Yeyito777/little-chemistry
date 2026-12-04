package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Fluent authoring for {@link DynamicRig}, shaped like vanilla {@code PartDefinition}/{@code CubeListBuilder}:
 *
 * <pre>{@code
 * DynamicRigBuilder rig = new DynamicRigBuilder();
 * rig.bone("body", null).pivot(0, 14, 0).texOffs(0, 0).addBox(-5, -4, -9, 10, 8, 18);
 * rig.bone("head", "body").pivot(0, -2, -9).texOffs(0, 26).addBox(-3, -3, -6, 6, 6, 6);
 * rig.rotate("head", "head_pitch", "head_yaw", null);
 * DynamicRig built = rig.build();
 * }</pre>
 */
public final class DynamicRigBuilder {
	private final List<Bone> bones = new ArrayList<>();
	private final List<DynamicRigAnimation> animations = new ArrayList<>();
	private final List<String> states = new ArrayList<>();

	/** Adds a bone; {@code parent} is another bone ID, null for the model root, or an armor anchor such as "body". */
	public Bone bone(String id, String parent) {
		Bone bone = new Bone(id, parent);
		bones.add(bone);
		return bone;
	}

	/** Rotation channel, degrees added to the rest rotation; each axis is an expression or null. */
	public DynamicRigBuilder rotate(String bone, String x, String y, String z) {
		return animate(bone, DynamicRigAnimation.Target.ROTATION, x, y, z);
	}

	/** Position channel, pixels added to the rest pivot. */
	public DynamicRigBuilder move(String bone, String x, String y, String z) {
		return animate(bone, DynamicRigAnimation.Target.POSITION, x, y, z);
	}

	/** Scale channel, multiplier per axis (0 hides the bone and its children). */
	public DynamicRigBuilder scale(String bone, String x, String y, String z) {
		return animate(bone, DynamicRigAnimation.Target.SCALE, x, y, z);
	}

	public DynamicRigBuilder animate(String bone, DynamicRigAnimation.Target target, String x, String y, String z) {
		animations.add(new DynamicRigAnimation(bone, target, x, y, z));
		return this;
	}

	/** Declares {@code state.<name>}; entity behavior sets it via {@code state.setDouble/setBoolean(name, ...)}. */
	public DynamicRigBuilder state(String name) {
		states.add(name);
		return this;
	}

	public DynamicRig build() {
		List<DynamicRigBone> built = new ArrayList<>(bones.size());
		for (Bone bone : bones) built.add(bone.build());
		return new DynamicRig(built, animations, states);
	}

	public static final class Bone {
		private final String id;
		private final String parent;
		private float pivotX, pivotY, pivotZ;
		private float rotationX, rotationY, rotationZ;
		private int u, v;
		private boolean mirror;
		private float inflate;
		private final List<DynamicRigCube> cubes = new ArrayList<>();
		private final Map<DynamicRigFace, DynamicRigFaceUv> pendingFaces = new EnumMap<>(DynamicRigFace.class);

		private Bone(String id, String parent) {
			this.id = id;
			this.parent = parent;
		}

		public Bone pivot(float x, float y, float z) {
			pivotX = x;
			pivotY = y;
			pivotZ = z;
			return this;
		}

		/** Rest rotation in degrees. */
		public Bone rotation(float x, float y, float z) {
			rotationX = x;
			rotationY = y;
			rotationZ = z;
			return this;
		}

		/** Box-UV corner for the following boxes. */
		public Bone texOffs(int u, int v) {
			this.u = u;
			this.v = v;
			return this;
		}

		/** Mirrors the following boxes' UVs left-right, like vanilla's mirror(). */
		public Bone mirror(boolean value) {
			mirror = value;
			return this;
		}

		public Bone mirror() {
			return mirror(true);
		}

		/** Grows the following boxes on every side without moving their UVs (vanilla CubeDeformation). */
		public Bone inflate(float value) {
			inflate = value;
			return this;
		}

		/** Overrides one face of the next box with an explicit skin rectangle. */
		public Bone face(DynamicRigFace face, float u0, float v0, float u1, float v1) {
			pendingFaces.put(face, new DynamicRigFaceUv(u0, v0, u1, v1));
			return this;
		}

		public Bone addBox(float x, float y, float z, float width, float height, float depth) {
			cubes.add(new DynamicRigCube(x, y, z, width, height, depth, u, v, inflate, mirror, pendingFaces));
			pendingFaces.clear();
			return this;
		}

		private DynamicRigBone build() {
			return new DynamicRigBone(id, parent, pivotX, pivotY, pivotZ, rotationX, rotationY, rotationZ, cubes);
		}
	}
}
