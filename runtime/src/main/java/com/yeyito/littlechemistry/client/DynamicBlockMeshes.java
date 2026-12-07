package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.util.LightCoordsUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Block-space geometry of a placed generated block, built once per model (and assembly cell, fence connections) and
 * replayed every frame. Building walks plates, rotations, and texture filters for every element and texture, which cost
 * ~20 µs per block per frame on real catalogs; replay only transforms and writes the vertices. The mesh is recorded
 * from {@link DynamicBlockModelRenderer} itself with marker light values, so it draws exactly what that would.
 */
final class DynamicBlockMeshes {
	/**
	 * Vertex floats: x, y, z, u, v, normal x, y, z, light slot (face ordinal, or {@link #ALL_FACES}), and the face
	 * ordinal a solid neighbour on that side hides the quad behind (-1 when the quad is not on the block's surface).
	 */
	static final int STRIDE = 10;
	static final int ALL_FACES = 6;
	private static final int MAX_CACHED = 1024;
	private static final int[] MARKERS = new int[Direction.values().length];
	private static final int ALL_FACES_MARKER;
	private static final Map<Key, Mesh> MESHES = new ConcurrentHashMap<>();

	static {
		int all = 0;
		for (int face = 0; face < MARKERS.length; face++) {
			MARKERS[face] = LightCoordsUtil.pack(face + 1, 14 - face);
			all = LightCoordsUtil.max(all, MARKERS[face]);
		}
		ALL_FACES_MARKER = all;
	}

	private DynamicBlockMeshes() {
	}

	/** One texture's vertices, in quads of four. */
	record Group(String textureId, float[] vertices) {
	}

	/** Groups in the order textures are drawn (sorted IDs, like the renderer always drew them). */
	record Mesh(List<Group> groups, List<String> textureIds) {
		Mesh(List<Group> groups) {
			this(List.copyOf(groups), groups.stream().map(Group::textureId).toList());
		}
	}

	static Mesh mesh(DynamicBlockShape shape, DynamicBlockModel model, List<DynamicBlockModelElement> assemblyElements,
			boolean north, boolean east, boolean south, boolean west) {
		int fence = shape == DynamicBlockShape.FENCE && assemblyElements == null
				? (north ? 1 : 0) | (east ? 2 : 0) | (south ? 4 : 0) | (west ? 8 : 0) : 0;
		Key key = new Key(model, assemblyElements, assemblyElements == null ? shape : DynamicBlockShape.CUSTOM, fence);
		Mesh cached = MESHES.get(key);
		if (cached != null) return cached;
		Mesh built = build(key.shape, model, assemblyElements, north, east, south, west);
		if (MESHES.size() >= MAX_CACHED) MESHES.clear();
		MESHES.put(key, built);
		return built;
	}

	static void clear() {
		MESHES.clear();
	}

	/**
	 * Draws the group for {@code textureId} (or every group when null) lit by the six per-face light values, leaving
	 * out surface quads whose model-space side is set in {@code hiddenSides} (bit per face ordinal).
	 */
	static void draw(Mesh mesh, String textureId, PoseStack.Pose pose, VertexConsumer vertices, int[] faceLight, int overlay,
			int hiddenSides) {
		int all = 0;
		for (int light : faceLight) all = LightCoordsUtil.max(all, light);
		for (Group group : mesh.groups) {
			if (textureId != null && !textureId.equals(group.textureId)) continue;
			float[] data = group.vertices;
			for (int index = 0; index < data.length; index += STRIDE) {
				int cull = (int) data[index + 9];
				if (cull >= 0 && (hiddenSides & 1 << cull) != 0) {
					index += STRIDE * 3;
					continue;
				}
				int slot = (int) data[index + 8];
				float u = data[index + 3];
				float v = data[index + 4];
				vertices.addVertex(pose, data[index], data[index + 1], data[index + 2])
						.setColor(255, 255, 255, 255)
						.setUv(u, v)
						.setUv3(u, v)
						.setOverlay(overlay)
						.setLight(slot == ALL_FACES ? all : faceLight[slot])
						.setNormal(pose, data[index + 5], data[index + 6], data[index + 7]);
			}
		}
	}

	private static Mesh build(DynamicBlockShape shape, DynamicBlockModel model,
			List<DynamicBlockModelElement> assemblyElements, boolean north, boolean east, boolean south, boolean west) {
		TreeSet<String> textureIds = new TreeSet<>();
		if (assemblyElements == null) {
			textureIds.addAll(model.referencedTextureIds());
		} else {
			for (DynamicBlockModelElement element : assemblyElements) {
				for (DynamicBlockModelFace face : element.faces().values()) textureIds.add(face.texture());
			}
		}
		PoseStack.Pose identity = new PoseStack().last();
		Map<String, float[]> recorded = new LinkedHashMap<>();
		for (String textureId : textureIds) {
			Recorder recorder = new Recorder();
			if (assemblyElements != null) {
				DynamicBlockModelRenderer.renderElements(model, assemblyElements, textureId, identity, recorder,
						MARKERS, OverlayTexture.NO_OVERLAY);
			} else {
				DynamicBlockModelRenderer.render(shape, model, textureId, identity, recorder, MARKERS,
						OverlayTexture.NO_OVERLAY, north, east, south, west);
			}
			recorded.put(textureId, recorder.finish());
		}
		List<Group> groups = new ArrayList<>(recorded.size());
		recorded.forEach((id, vertices) -> groups.add(new Group(id, vertices)));
		return new Mesh(List.copyOf(groups));
	}

	static int slotFor(int light) {
		if (light == ALL_FACES_MARKER) return ALL_FACES;
		for (int face = 0; face < MARKERS.length; face++) if (MARKERS[face] == light) return face;
		throw new IllegalStateException("Block geometry used a light value the mesh cannot replay");
	}

	/** The face ordinal whose block side the quad at {@code start} lies flat on, facing out; -1 otherwise. */
	static int surfaceSide(float[] data, int start) {
		for (Direction side : Direction.values()) {
			if (data[start + 5] != side.getStepX() || data[start + 6] != side.getStepY()
					|| data[start + 7] != side.getStepZ()) continue;
			int axis = side.getAxis().ordinal();
			float plane = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0F : 0.0F;
			for (int corner = 0; corner < 4; corner++) {
				if (Math.abs(data[start + corner * STRIDE + axis] - plane) > 1.0E-4F) return -1;
			}
			return side.ordinal();
		}
		return -1;
	}

	/** Captures the renderer's output in block space; positions and normals arrive already posed. */
	private static final class Recorder implements VertexConsumer {
		private float[] data = new float[STRIDE * 64];
		private int size;
		private int vertex = -1;

		@Override public VertexConsumer addVertex(float x, float y, float z) {
			vertex = size;
			size += STRIDE;
			if (size > data.length) data = Arrays.copyOf(data, Math.max(size, data.length * 2));
			data[vertex] = x;
			data[vertex + 1] = y;
			data[vertex + 2] = z;
			return this;
		}

		@Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
		@Override public VertexConsumer setColor(int color) { return this; }

		@Override public VertexConsumer setUv(float u, float v) {
			data[vertex + 3] = u;
			data[vertex + 4] = v;
			return this;
		}

		@Override public VertexConsumer setUv1(int u, int v) { return this; }

		@Override public VertexConsumer setUv2(int u, int v) {
			data[vertex + 8] = slotFor(u & 0xFFFF | v << 16);
			return this;
		}

		@Override public VertexConsumer setUv3(float u, float v) { return this; }

		@Override public VertexConsumer setNormal(float x, float y, float z) {
			data[vertex + 5] = x;
			data[vertex + 6] = y;
			data[vertex + 7] = z;
			return this;
		}

		@Override public VertexConsumer setLineWidth(float width) { return this; }

		float[] finish() {
			for (int quad = 0; quad + STRIDE * 4 <= size; quad += STRIDE * 4) {
				int side = surfaceSide(data, quad);
				for (int corner = 0; corner < 4; corner++) data[quad + corner * STRIDE + 9] = side;
			}
			return Arrays.copyOf(data, size);
		}
	}

	/** Models and element lists are immutable and owned by one catalog revision, so identity is the key. */
	private record Key(DynamicBlockModel model, List<DynamicBlockModelElement> elements, DynamicBlockShape shape,
			int fence) {
		@Override public boolean equals(Object other) {
			return other instanceof Key key && key.model == model && key.elements == elements && key.shape == shape
					&& key.fence == fence;
		}

		@Override public int hashCode() {
			return ((System.identityHashCode(model) * 31 + System.identityHashCode(elements)) * 31 + shape.ordinal())
					* 31 + fence;
		}
	}
}
