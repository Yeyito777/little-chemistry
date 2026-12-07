package com.yeyito.littlechemistry.content;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Bakes a posed rig into textured quads with exactly vanilla {@code ModelPart.Cube}'s vertex order, box-UV unwrap,
 * mirroring and transforms. The client renders through real ModelParts; this is the side-independent twin used by
 * previews, culling bounds and tests (which check it against ModelPart vertex for vertex).
 */
public final class DynamicRigMesh {
	private static final DynamicRigFace[] VANILLA_ORDER = {
			DynamicRigFace.TOP, DynamicRigFace.BOTTOM, DynamicRigFace.RIGHT,
			DynamicRigFace.FRONT, DynamicRigFace.LEFT, DynamicRigFace.BACK};

	private DynamicRigMesh() {
	}

	/**
	 * One quad in model pixel space (Y down, front -Z). {@code positions} holds four xyz vertices, {@code uvs} four
	 * normalized uv pairs in the same order, and {@code normal} the transformed unit normal.
	 */
	public record Quad(String bone, DynamicRigFace face, float[] positions, float[] uvs, float[] normal) {
	}

	/** Rest pose, no anchors, plain boxes (no plate extrusion; bounds and UV checks). */
	public static List<Quad> bake(DynamicRigPose compiled, int textureWidth, int textureHeight) {
		float[] pose = compiled.newPose();
		compiled.evaluate(null, pose);
		return bake(compiled, pose, textureWidth, textureHeight, anchor -> null);
	}

	/** Plain boxes, without {@link DynamicPlateExtrusion}. */
	public static List<Quad> bake(DynamicRigPose compiled, float[] pose, int textureWidth, int textureHeight,
			Function<String, Matrix4f> anchors) {
		return bake(compiled, pose, textureWidth, textureHeight, anchors, null);
	}

	/**
	 * Bakes a pose buffer from {@link DynamicRigPose#evaluate}. {@code anchors} supplies the transform of an external
	 * parent such as an armor anchor (null means identity). With the rig's {@code skin}, each cube is shaped exactly as
	 * the client's ModelParts draw it (see {@link DynamicBoxShaping}): the kept faces in box order, then any walls.
	 */
	public static List<Quad> bake(DynamicRigPose compiled, float[] pose, int textureWidth, int textureHeight,
			Function<String, Matrix4f> anchors, DynamicPlateExtrusion.Texels skin) {
		List<DynamicRigBone> bones = compiled.bones();
		Matrix4f[] transforms = new Matrix4f[bones.size()];
		List<Quad> quads = new ArrayList<>();
		for (int index = 0; index < bones.size(); index++) {
			Matrix4f parent;
			if (compiled.parent(index) >= 0) parent = transforms[compiled.parent(index)];
			else {
				Matrix4f anchor = compiled.anchor(index) == null ? null : anchors.apply(compiled.anchor(index));
				parent = anchor == null ? new Matrix4f() : anchor;
			}
			transforms[index] = boneTransform(parent, pose, index);
			DynamicRigBone bone = bones.get(index);
			for (DynamicRigCube cube : skin == null ? bone.cubes() : DynamicRigCube.liftedFlush(bone.cubes())) {
				cube(bone.id(), cube, transforms[index], textureWidth, textureHeight, skin, quads);
			}
		}
		return quads;
	}

	/** Parent * translate(pivot) * rotationZYX * scale, in pixels, as {@code ModelPart.translateAndRotate}. */
	public static Matrix4f boneTransform(Matrix4f parent, float[] pose, int bone) {
		int base = bone * DynamicRigPose.STRIDE;
		Matrix4f result = new Matrix4f(parent).translate(pose[base], pose[base + 1], pose[base + 2]);
		if (pose[base + 3] != 0 || pose[base + 4] != 0 || pose[base + 5] != 0) {
			result.rotate(new Quaternionf().rotationZYX(pose[base + 5], pose[base + 4], pose[base + 3]));
		}
		if (pose[base + 6] != 1 || pose[base + 7] != 1 || pose[base + 8] != 1) {
			result.scale(pose[base + 6], pose[base + 7], pose[base + 8]);
		}
		return result;
	}

	/** Axis-aligned bounds of every vertex, {minX,minY,minZ,maxX,maxY,maxZ} in model pixels. */
	public static float[] bounds(List<Quad> quads) {
		float[] result = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
		for (Quad quad : quads) {
			for (int vertex = 0; vertex < 4; vertex++) {
				for (int axis = 0; axis < 3; axis++) {
					float value = quad.positions()[vertex * 3 + axis];
					result[axis] = Math.min(result[axis], value);
					result[axis + 3] = Math.max(result[axis + 3], value);
				}
			}
		}
		if (quads.isEmpty()) return new float[6];
		return result;
	}

	private static void cube(String bone, DynamicRigCube cube, Matrix4f transform, int textureWidth, int textureHeight,
			DynamicPlateExtrusion.Texels skin, List<Quad> output) {
		float minX = cube.x() - cube.inflate();
		float minY = cube.y() - cube.inflate();
		float minZ = cube.z() - cube.inflate();
		float maxX = cube.x() + cube.width() + cube.inflate();
		float maxY = cube.y() + cube.height() + cube.inflate();
		float maxZ = cube.z() + cube.depth() + cube.inflate();
		if (cube.mirror()) {
			float swap = maxX;
			maxX = minX;
			minX = swap;
		}
		float[] t0 = {minX, minY, minZ};
		float[] t1 = {maxX, minY, minZ};
		float[] t2 = {maxX, maxY, minZ};
		float[] t3 = {minX, maxY, minZ};
		float[] l0 = {minX, minY, maxZ};
		float[] l1 = {maxX, minY, maxZ};
		float[] l2 = {maxX, maxY, maxZ};
		float[] l3 = {minX, maxY, maxZ};
		float w = cube.width();
		float h = cube.height();
		float d = cube.depth();
		float u0 = cube.u();
		float u1 = u0 + d;
		float u2 = u0 + d + w;
		float u22 = u0 + d + w + w;
		float u3 = u0 + d + w + d;
		float u4 = u0 + d + w + d + w;
		float v0 = cube.v();
		float v1 = v0 + d;
		float v2 = v0 + d + h;
		List<DynamicPlateExtrusion.Face<DynamicRigFace>> faces = new ArrayList<>(6);
		List<Quad> local = new ArrayList<>(6);
		for (DynamicRigFace face : VANILLA_ORDER) {
			float[][] vertices;
			float[] rect;
			switch (face) {
				case TOP -> { vertices = new float[][] {l1, l0, t0, t1}; rect = new float[] {u1, v0, u2, v1}; }
				case BOTTOM -> { vertices = new float[][] {t2, t3, l3, l2}; rect = new float[] {u2, v1, u22, v0}; }
				case RIGHT -> { vertices = new float[][] {t0, l0, l3, t3}; rect = new float[] {u0, v1, u1, v2}; }
				case FRONT -> { vertices = new float[][] {t1, t0, t3, t2}; rect = new float[] {u1, v1, u2, v2}; }
				case LEFT -> { vertices = new float[][] {l1, t1, t2, l2}; rect = new float[] {u2, v1, u3, v2}; }
				default -> { vertices = new float[][] {l0, l1, l2, l3}; rect = new float[] {u3, v1, u4, v2}; }
			}
			DynamicRigFaceUv explicit = cube.faceUvs().get(face);
			if (explicit != null) rect = new float[] {explicit.u0(), explicit.v0(), explicit.u1(), explicit.v1()};
			Quad quad = polygon(bone, face, vertices, rect, textureWidth, textureHeight, cube.mirror(), IDENTITY);
			local.add(quad);
			if (skin != null) {
				float[] texels = quad.uvs().clone();
				for (int index = 0; index < 8; index += 2) {
					texels[index] *= textureWidth;
					texels[index + 1] *= textureHeight;
				}
				faces.add(new DynamicPlateExtrusion.Face<>(quad.positions(), texels, skin, face));
			}
		}
		DynamicPlateExtrusion.Plate<DynamicRigFace> plate = skin == null ? null : DynamicBoxShaping.shape(faces);
		if (plate == null) {
			for (Quad quad : local) {
				output.add(new Quad(bone, quad.face(), transform(transform, quad.positions()), quad.uvs(),
						normal(transform, quad.normal())));
			}
			return;
		}
		for (DynamicPlateExtrusion.Face<DynamicRigFace> kept : plate.kept()) {
			Quad quad = local.get(indexOf(local, kept.tag()));
			output.add(new Quad(bone, quad.face(), transform(transform, kept.positions()), quad.uvs(),
					normal(transform, quad.normal())));
		}
		for (DynamicPlateExtrusion.Wall<DynamicRigFace> wall : plate.walls()) {
			output.add(new Quad(bone, wall.source(), transform(transform, wall.positions()),
					new float[] {wall.u(), wall.v(), wall.u(), wall.v(), wall.u(), wall.v(), wall.u(), wall.v()},
					normal(transform, wall.normal())));
		}
	}

	private static final Matrix4f IDENTITY = new Matrix4f();

	private static int indexOf(List<Quad> quads, DynamicRigFace face) {
		for (int index = 0; index < quads.size(); index++) if (quads.get(index).face() == face) return index;
		throw new IllegalStateException(String.valueOf(face));
	}

	private static float[] transform(Matrix4f transform, float[] positions) {
		float[] result = new float[12];
		Vector3f scratch = new Vector3f();
		for (int corner = 0; corner < 4; corner++) {
			transform.transformPosition(positions[corner * 3], positions[corner * 3 + 1], positions[corner * 3 + 2], scratch);
			result[corner * 3] = scratch.x;
			result[corner * 3 + 1] = scratch.y;
			result[corner * 3 + 2] = scratch.z;
		}
		return result;
	}

	private static float[] normal(Matrix4f transform, float[] normal) {
		Vector3f result = transform.transformDirection(normal[0], normal[1], normal[2], new Vector3f());
		if (result.lengthSquared() > 0) result.normalize();
		return new float[] {result.x, result.y, result.z};
	}

	private static Quad polygon(String bone, DynamicRigFace face, float[][] vertices, float[] rect,
			int textureWidth, int textureHeight, boolean mirror, Matrix4f transform) {
		float[][] uv = {
				{rect[2] / textureWidth, rect[1] / textureHeight},
				{rect[0] / textureWidth, rect[1] / textureHeight},
				{rect[0] / textureWidth, rect[3] / textureHeight},
				{rect[2] / textureWidth, rect[3] / textureHeight}};
		int[] order = mirror ? new int[] {3, 2, 1, 0} : new int[] {0, 1, 2, 3};
		float[] positions = new float[12];
		float[] uvs = new float[8];
		Vector3f scratch = new Vector3f();
		for (int slot = 0; slot < 4; slot++) {
			int source = order[slot];
			transform.transformPosition(vertices[source][0], vertices[source][1], vertices[source][2], scratch);
			positions[slot * 3] = scratch.x;
			positions[slot * 3 + 1] = scratch.y;
			positions[slot * 3 + 2] = scratch.z;
			uvs[slot * 2] = uv[source][0];
			uvs[slot * 2 + 1] = uv[source][1];
		}
		var direction = face.vanilla();
		if (mirror && direction.getAxis() == net.minecraft.core.Direction.Axis.X) direction = direction.getOpposite();
		Vector3f normal = transform.transformDirection(direction.getStepX(), direction.getStepY(), direction.getStepZ(),
				new Vector3f());
		if (normal.lengthSquared() > 0) normal.normalize();
		return new Quad(bone, face, positions, uvs, new float[] {normal.x, normal.y, normal.z});
	}
}
