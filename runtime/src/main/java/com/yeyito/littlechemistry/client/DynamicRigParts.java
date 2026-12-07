package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;
import com.yeyito.littlechemistry.content.DynamicRig;
import com.yeyito.littlechemistry.content.DynamicRigBone;
import com.yeyito.littlechemistry.content.DynamicRigCube;
import com.yeyito.littlechemistry.content.DynamicRigFace;
import com.yeyito.littlechemistry.content.DynamicRigFaceUv;
import com.yeyito.littlechemistry.content.DynamicRigPose;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Real vanilla ModelParts built from a rig, plus the compiled channels that pose them. Rendering, lighting, the hurt
 * overlay, outlines and invisibility then come from Minecraft's own model pipeline.
 */
final class DynamicRigParts {
	private static final Direction[] POLYGON_ORDER = {
			Direction.DOWN, Direction.UP, Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH};

	final DynamicRigPose pose;
	/** Parts in {@link DynamicRigPose#bones()} order. */
	final ModelPart[] parts;
	/** Top-level parts keyed by the anchor they hang from ({@code null} key = model root). */
	final Map<String, Map<String, ModelPart>> topLevel = new LinkedHashMap<>();
	private final float[] poseBuffer;

	private DynamicRigParts(DynamicRigPose pose, int textureWidth, int textureHeight, DynamicPlateExtrusion.Texels skin) {
		this.pose = pose;
		this.poseBuffer = pose.newPose();
		List<DynamicRigBone> bones = pose.bones();
		parts = new ModelPart[bones.size()];
		List<Map<String, ModelPart>> children = new ArrayList<>(bones.size());
		for (int index = 0; index < bones.size(); index++) children.add(new LinkedHashMap<>());
		// Parent-first order reversed builds every child before the part whose children map holds it.
		for (int index = bones.size() - 1; index >= 0; index--) {
			DynamicRigBone bone = bones.get(index);
			List<ModelPart.Cube> cubes = new ArrayList<>(bone.cubes().size());
			// With a skin, cubes are drawn as DynamicRigMesh bakes them: flush cubes lifted, every box shaped.
			List<DynamicRigCube> drawn = skin == null ? bone.cubes() : DynamicRigCube.liftedFlush(bone.cubes());
			for (DynamicRigCube cube : drawn) cubes.add(cube(cube, textureWidth, textureHeight, skin));
			Map<String, ModelPart> ownChildren = reversed(children.get(index));
			ModelPart part = new ModelPart(cubes, ownChildren);
			part.setInitialPose(PartPose.offsetAndRotation(bone.pivotX(), bone.pivotY(), bone.pivotZ(),
					(float) Math.toRadians(bone.rotationX()), (float) Math.toRadians(bone.rotationY()),
					(float) Math.toRadians(bone.rotationZ())));
			part.resetPose();
			parts[index] = part;
			if (pose.parent(index) >= 0) children.get(pose.parent(index)).put(bone.id(), part);
			else topLevel.computeIfAbsent(pose.anchor(index), ignored -> new LinkedHashMap<>()).put(bone.id(), part);
		}
		topLevel.replaceAll((anchor, map) -> reversed(map));
	}

	/** {@code skin} holds the pixels the rig samples; every cube is then shaped by {@code DynamicBoxShaping}. */
	static DynamicRigParts build(DynamicRig rig, Set<DynamicRigSource> allowed, int textureWidth, int textureHeight,
			DynamicPlateExtrusion.Texels skin) {
		return new DynamicRigParts(DynamicRigPose.compile(rig, allowed), textureWidth, textureHeight, skin);
	}

	/** Model root holding every top-level bone; entity rigs have no anchors. */
	ModelPart root() {
		return new ModelPart(List.of(), topLevel.getOrDefault(null, Map.of()));
	}

	/** Evaluates every channel and writes the result into the ModelParts. */
	void apply(double[] sources) {
		pose.evaluate(sources, poseBuffer);
		applyPose(poseBuffer);
	}

	/** Writes an already evaluated pose buffer (see {@link DynamicRigPose#evaluate}) into the ModelParts. */
	void applyPose(float[] poseBuffer) {
		for (int index = 0; index < parts.length; index++) {
			ModelPart part = parts[index];
			int base = index * DynamicRigPose.STRIDE;
			part.x = poseBuffer[base];
			part.y = poseBuffer[base + 1];
			part.z = poseBuffer[base + 2];
			part.xRot = poseBuffer[base + 3];
			part.yRot = poseBuffer[base + 4];
			part.zRot = poseBuffer[base + 5];
			part.xScale = poseBuffer[base + 6];
			part.yScale = poseBuffer[base + 7];
			part.zScale = poseBuffer[base + 8];
			// A zero scale is the documented way to hide a part; skipping it avoids degenerate normals.
			part.visible = part.xScale != 0 && part.yScale != 0 && part.zScale != 0;
		}
	}

	static ModelPart.Cube cube(DynamicRigCube cube, int textureWidth, int textureHeight,
			DynamicPlateExtrusion.Texels skin) {
		ModelPart.Cube result = new ModelPart.Cube(cube.u(), cube.v(), cube.x(), cube.y(), cube.z(),
				cube.width(), cube.height(), cube.depth(), cube.inflate(), cube.inflate(), cube.inflate(),
				cube.mirror(), textureWidth, textureHeight, EnumSet.allOf(Direction.class));
		for (var entry : cube.faceUvs().entrySet()) {
			int index = polygonIndex(entry.getKey());
			DynamicRigFaceUv uv = entry.getValue();
			ModelPart.Vertex[] vertices = result.polygons[index].vertices().clone();
			// Mirrored polygons store reversed vertices; restore construction order before vanilla remaps and re-reverses.
			if (cube.mirror()) java.util.Collections.reverse(java.util.Arrays.asList(vertices));
			result.polygons[index] = new ModelPart.Polygon(vertices, uv.u0(), uv.v0(), uv.u1(), uv.v1(),
					textureWidth, textureHeight, cube.mirror(), entry.getKey().vanilla());
		}
		return DynamicPlateCube.shape(result, textureWidth, textureHeight, skin);
	}

	private static int polygonIndex(DynamicRigFace face) {
		for (int index = 0; index < POLYGON_ORDER.length; index++) if (POLYGON_ORDER[index] == face.vanilla()) return index;
		throw new IllegalStateException(String.valueOf(face));
	}

	private static Map<String, ModelPart> reversed(Map<String, ModelPart> map) {
		List<Map.Entry<String, ModelPart>> entries = new ArrayList<>(map.entrySet());
		java.util.Collections.reverse(entries);
		Map<String, ModelPart> result = new LinkedHashMap<>();
		for (var entry : entries) result.put(entry.getKey(), entry.getValue());
		return result;
	}
}
