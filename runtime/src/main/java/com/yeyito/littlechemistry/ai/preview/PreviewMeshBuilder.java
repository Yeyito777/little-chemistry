package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicBoxShaping;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds a {@link PreviewMesh} with a transform stack, so bone/pivot hierarchies adapt directly: push, translate to the
 * pivot, rotate, emit cuboids, pop. {@link #entityModelSpace()} switches to Minecraft's entity-model space (y down,
 * feet at y=24, front toward -Z) and {@link #boxUv} reproduces {@code ModelPart.Cube} exactly, including mirror.
 */
public final class PreviewMeshBuilder {
	private final List<PreviewQuad> quads = new ArrayList<>();
	private final Map<String, PreviewTexture> textures = new LinkedHashMap<>();
	private final Deque<float[]> stack = new ArrayDeque<>();
	/** Row-major 3x4 affine matrix: [m00 m01 m02 tx; m10 m11 m12 ty; m20 m21 m22 tz]. */
	private float[] matrix = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0};

	public PreviewMeshBuilder texture(PreviewTexture texture) {
		textures.put(texture.id(), texture);
		return this;
	}

	/** A texture registered so far, or null. */
	public PreviewTexture registered(String id) {
		return textures.get(id);
	}

	public PreviewMeshBuilder push() {
		stack.push(matrix.clone());
		return this;
	}

	public PreviewMeshBuilder pop() {
		matrix = stack.pop();
		return this;
	}

	public PreviewMeshBuilder translate(float x, float y, float z) {
		return multiply(new float[] {1, 0, 0, x, 0, 1, 0, y, 0, 0, 1, z});
	}

	public PreviewMeshBuilder scale(float x, float y, float z) {
		return multiply(new float[] {x, 0, 0, 0, 0, y, 0, 0, 0, 0, z, 0});
	}

	/** Minecraft {@code ModelPart} order: v' = Rz * Ry * Rx * v, angles in radians. */
	public PreviewMeshBuilder rotateZYX(float zRot, float yRot, float xRot) {
		if (zRot != 0) multiply(rotation(2, zRot));
		if (yRot != 0) multiply(rotation(1, yRot));
		if (xRot != 0) multiply(rotation(0, xRot));
		return this;
	}

	/** Applies an arbitrary affine transform, row-major 3x4 like {@link #matrix}. */
	public PreviewMeshBuilder transform(float[] rowMajor3x4) {
		if (rowMajor3x4.length != 12) throw new IllegalArgumentException("Affine transforms need 12 values");
		return multiply(rowMajor3x4.clone());
	}

	/** Maps Minecraft entity-model coordinates (as in {@code CubeListBuilder}) into preview space. */
	public PreviewMeshBuilder entityModelSpace() {
		return multiply(new float[] {-1, 0, 0, 0, 0, -1, 0, 24, 0, 0, 1, 0});
	}

	/** Emits one quad; {@code xyz} is in the current local space. */
	public PreviewMeshBuilder quad(float[] xyz, float[] uv, String texture, boolean shade) {
		float[] transformed = new float[12];
		for (int corner = 0; corner < 4; corner++) {
			float x = xyz[corner * 3];
			float y = xyz[corner * 3 + 1];
			float z = xyz[corner * 3 + 2];
			transformed[corner * 3] = matrix[0] * x + matrix[1] * y + matrix[2] * z + matrix[3];
			transformed[corner * 3 + 1] = matrix[4] * x + matrix[5] * y + matrix[6] * z + matrix[7];
			transformed[corner * 3 + 2] = matrix[8] * x + matrix[9] * y + matrix[10] * z + matrix[11];
		}
		quads.add(new PreviewQuad(transformed, uv.clone(), texture, shade));
		return this;
	}

	/**
	 * Minecraft's box-UV cuboid ({@code CubeListBuilder.texOffs(u,v).addBox(...)} with a {@code CubeDeformation}):
	 * the net starts at {@code (u, v)} and spans {@code 2*(d+w)} by {@code d+h} texels.
	 */
	public PreviewMeshBuilder boxUv(String texture, float u, float v, float minX, float minY, float minZ,
			float width, float height, float depth, float growX, float growY, float growZ, boolean mirror) {
		return boxUv(texture, u, v, minX, minY, minZ, width, height, depth, growX, growY, growZ, mirror, false);
	}

	/**
	 * {@code shaped} draws the box as the game does for LC-textured boxes ({@link DynamicBoxShaping}: floating caps
	 * hidden, coplanar sides parted, thin cut-outs extruded), sampling the registered {@code texture}; the plain
	 * mannequin and vanilla-profile bodies pass false.
	 */
	public PreviewMeshBuilder boxUv(String texture, float u, float v, float minX, float minY, float minZ,
			float width, float height, float depth, float growX, float growY, float growZ, boolean mirror, boolean shaped) {
		float maxX = minX + width + growX;
		float maxY = minY + height + growY;
		float maxZ = minZ + depth + growZ;
		minX -= growX;
		minY -= growY;
		minZ -= growZ;
		if (mirror) {
			float swap = maxX;
			maxX = minX;
			minX = swap;
		}
		float[] t0 = {minX, minY, minZ}, t1 = {maxX, minY, minZ}, t2 = {maxX, maxY, minZ}, t3 = {minX, maxY, minZ};
		float[] l0 = {minX, minY, maxZ}, l1 = {maxX, minY, maxZ}, l2 = {maxX, maxY, maxZ}, l3 = {minX, maxY, maxZ};
		float u0 = u, u1 = u + depth, u2 = u + depth + width, u22 = u + depth + width + width;
		float u3 = u + depth + width + depth, u4 = u + depth + width + depth + width;
		float v0 = v, v1 = v + depth, v2 = v + depth + height;
		List<float[][]> faces = List.of(
				polygon(mirror, u1, v0, u2, v1, l1, l0, t0, t1),
				polygon(mirror, u2, v1, u22, v0, t2, t3, l3, l2),
				polygon(mirror, u0, v1, u1, v2, t0, l0, l3, t3),
				polygon(mirror, u1, v1, u2, v2, t1, t0, t3, t2),
				polygon(mirror, u2, v1, u3, v2, l1, t1, t2, l2),
				polygon(mirror, u3, v1, u4, v2, l0, l1, l2, l3));
		PreviewTexture registered = textures.get(texture);
		if (!shaped || registered == null) {
			for (float[][] face : faces) quad(face[0], face[1], texture, true);
			return this;
		}
		DynamicPlateExtrusion.Texels texels = new DynamicPlateExtrusion.Texels(registered.width(), registered.height(),
				registered.argb());
		List<DynamicPlateExtrusion.Face<String>> plateFaces = new ArrayList<>(6);
		for (float[][] face : faces) plateFaces.add(new DynamicPlateExtrusion.Face<>(face[0], face[1], texels, texture));
		return plate(plateFaces, DynamicBoxShaping.shape(plateFaces));
	}

	/**
	 * Emits {@code faces} (each sampling the registered texture its tag names) as drawn, or, when {@code plate} is
	 * not null, its kept faces followed by its walls, exactly as the client renderers do.
	 */
	public PreviewMeshBuilder plate(List<DynamicPlateExtrusion.Face<String>> faces,
			DynamicPlateExtrusion.Plate<String> plate) {
		if (plate == null) {
			for (DynamicPlateExtrusion.Face<String> face : faces) quad(face.positions(), face.texels(), face.tag(), true);
			return this;
		}
		for (DynamicPlateExtrusion.Face<String> face : plate.kept()) quad(face.positions(), face.texels(), face.tag(), true);
		for (DynamicPlateExtrusion.Wall<String> wall : plate.walls()) {
			PreviewTexture source = textures.get(wall.source());
			float u = wall.u() * source.width();
			float v = wall.v() * source.height();
			quad(wall.positions(), new float[] {u, v, u, v, u, v, u, v}, wall.source(), true);
		}
		return this;
	}

	public PreviewMesh build() {
		return new PreviewMesh(quads, textures);
	}

	/** One box face as {xyz, uv}: vanilla's corner order, reversed when mirrored. */
	private static float[][] polygon(boolean mirror, float u0, float v0, float u1, float v1, float[]... corners) {
		float[][] uvs = {{u1, v0}, {u0, v0}, {u0, v1}, {u1, v1}};
		float[] xyz = new float[12];
		float[] uv = new float[8];
		for (int index = 0; index < 4; index++) {
			int source = mirror ? 3 - index : index;
			System.arraycopy(corners[source], 0, xyz, index * 3, 3);
			uv[index * 2] = uvs[source][0];
			uv[index * 2 + 1] = uvs[source][1];
		}
		return new float[][] {xyz, uv};
	}

	private PreviewMeshBuilder multiply(float[] right) {
		float[] left = matrix;
		float[] result = new float[12];
		for (int row = 0; row < 3; row++) {
			for (int column = 0; column < 4; column++) {
				float value = left[row * 4] * right[column] + left[row * 4 + 1] * right[4 + column]
						+ left[row * 4 + 2] * right[8 + column];
				if (column == 3) value += left[row * 4 + 3];
				result[row * 4 + column] = value;
			}
		}
		matrix = result;
		return this;
	}

	private static float[] rotation(int axis, float angle) {
		float cos = (float) StrictMath.cos(angle);
		float sin = (float) StrictMath.sin(angle);
		return switch (axis) {
			case 0 -> new float[] {1, 0, 0, 0, 0, cos, -sin, 0, 0, sin, cos, 0};
			case 1 -> new float[] {cos, 0, sin, 0, 0, 1, 0, 0, -sin, 0, cos, 0};
			default -> new float[] {cos, -sin, 0, 0, sin, cos, 0, 0, 0, 0, 1, 0};
		};
	}
}
