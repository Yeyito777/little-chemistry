package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yeyito.littlechemistry.content.DynamicBoxShaping;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * A vanilla cube as {@link DynamicBoxShaping} draws it: its {@link #polygons} are the kept faces (vanilla's own
 * polygons, moved only where two would share a plane, so lighting, overlays and GUI extents behave as before) and
 * {@link #walls} are any plate walls replacing its narrow sides. Drawn through Minecraft's model pipeline like any other
 * cube.
 */
final class DynamicPlateCube extends ModelPart.Cube {
	private static final Direction[] POLYGON_ORDER = {
			Direction.DOWN, Direction.UP, Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH};

	final ModelPart.Polygon[] walls;

	private DynamicPlateCube(ModelPart.Cube cube, float textureWidth, float textureHeight, ModelPart.Polygon[] kept,
			ModelPart.Polygon[] walls) {
		// Every slot is overwritten below; the directions only size the polygon array.
		super(0, 0, cube.minX, cube.minY, cube.minZ, cube.maxX - cube.minX, cube.maxY - cube.minY,
				cube.maxZ - cube.minZ, 0, 0, 0, false, textureWidth, textureHeight, slots(kept.length));
		System.arraycopy(kept, 0, polygons, 0, kept.length);
		this.walls = walls;
	}

	private static Set<Direction> slots(int count) {
		return count == 0 ? EnumSet.noneOf(Direction.class) : EnumSet.copyOf(Arrays.asList(POLYGON_ORDER).subList(0, count));
	}

	/**
	 * {@code cube} (polygons as vanilla built them, any per-face UV overrides applied) shaped against {@code texels}
	 * when {@link DynamicBoxShaping} changes anything, else {@code cube} itself.
	 */
	static ModelPart.Cube shape(ModelPart.Cube cube, int textureWidth, int textureHeight,
			DynamicPlateExtrusion.Texels texels) {
		if (texels == null || cube.polygons.length == 0) return cube;
		List<DynamicPlateExtrusion.Face<Integer>> faces = new ArrayList<>(cube.polygons.length);
		for (int index = 0; index < cube.polygons.length; index++) {
			ModelPart.Vertex[] vertices = cube.polygons[index].vertices();
			float[] positions = new float[12];
			float[] uvs = new float[8];
			for (int corner = 0; corner < 4; corner++) {
				positions[corner * 3] = vertices[corner].x();
				positions[corner * 3 + 1] = vertices[corner].y();
				positions[corner * 3 + 2] = vertices[corner].z();
				uvs[corner * 2] = vertices[corner].u() * textureWidth;
				uvs[corner * 2 + 1] = vertices[corner].v() * textureHeight;
			}
			faces.add(new DynamicPlateExtrusion.Face<>(positions, uvs, texels, index));
		}
		DynamicPlateExtrusion.Plate<Integer> plate = DynamicBoxShaping.shape(faces);
		if (plate == null) return cube;
		ModelPart.Polygon[] kept = new ModelPart.Polygon[plate.kept().size()];
		for (int slot = 0; slot < kept.length; slot++) {
			DynamicPlateExtrusion.Face<Integer> face = plate.kept().get(slot);
			ModelPart.Polygon original = cube.polygons[face.tag()];
			if (face == faces.get(face.tag())) {
				kept[slot] = original;
				continue;
			}
			ModelPart.Vertex[] moved = new ModelPart.Vertex[4];
			for (int corner = 0; corner < 4; corner++) {
				ModelPart.Vertex vertex = original.vertices()[corner];
				moved[corner] = new ModelPart.Vertex(face.positions()[corner * 3], face.positions()[corner * 3 + 1],
						face.positions()[corner * 3 + 2], vertex.u(), vertex.v());
			}
			kept[slot] = new ModelPart.Polygon(moved, original.normal());
		}
		ModelPart.Polygon[] walls = new ModelPart.Polygon[plate.walls().size()];
		for (int index = 0; index < walls.length; index++) {
			DynamicPlateExtrusion.Wall<Integer> wall = plate.walls().get(index);
			ModelPart.Vertex[] vertices = new ModelPart.Vertex[4];
			for (int corner = 0; corner < 4; corner++) {
				vertices[corner] = new ModelPart.Vertex(wall.positions()[corner * 3], wall.positions()[corner * 3 + 1],
						wall.positions()[corner * 3 + 2], wall.u(), wall.v());
			}
			walls[index] = new ModelPart.Polygon(vertices,
					new Vector3f(wall.normal()[0], wall.normal()[1], wall.normal()[2]));
		}
		return new DynamicPlateCube(cube, textureWidth, textureHeight, kept, walls);
	}

	/** Every polygon drawn, kept faces first: what {@code DynamicRigMesh} bakes for the same cube. */
	List<ModelPart.Polygon> allPolygons() {
		List<ModelPart.Polygon> result = new ArrayList<>(List.of(polygons));
		result.addAll(List.of(walls));
		return result;
	}

	@Override
	public void compile(PoseStack.Pose pose, VertexConsumer buffer, int lightCoords, int overlayCoords, int color) {
		super.compile(pose, buffer, lightCoords, overlayCoords, color);
		Matrix4f matrix = pose.pose();
		Vector3f scratch = new Vector3f();
		for (ModelPart.Polygon polygon : walls) {
			Vector3f normal = pose.transformNormal(polygon.normal(), scratch);
			float normalX = normal.x();
			float normalY = normal.y();
			float normalZ = normal.z();
			for (ModelPart.Vertex vertex : polygon.vertices()) {
				Vector3f position = matrix.transformPosition(vertex.worldX(), vertex.worldY(), vertex.worldZ(), scratch);
				buffer.addVertex(position.x(), position.y(), position.z(), color, vertex.u(), vertex.v(),
						overlayCoords, lightCoords, normalX, normalY, normalZ);
			}
		}
	}
}
