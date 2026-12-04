package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yeyito.littlechemistry.content.DynamicPlateExtrusion;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * A vanilla cube that {@link DynamicPlateExtrusion} turned into a plate: its {@link #polygons} are the kept broad faces
 * (vanilla's own polygons, so lighting, overlays and GUI extents behave as before) and {@link #walls} replace its four
 * narrow sides. Drawn through Minecraft's model pipeline like any other cube.
 */
final class DynamicPlateCube extends ModelPart.Cube {
	private static final Direction[] POLYGON_ORDER = {
			Direction.DOWN, Direction.UP, Direction.WEST, Direction.NORTH, Direction.EAST, Direction.SOUTH};

	final ModelPart.Polygon[] walls;

	private DynamicPlateCube(int u, int v, float x, float y, float z, float width, float height, float depth,
			float grow, boolean mirror, float textureWidth, float textureHeight, Set<Direction> kept,
			ModelPart.Polygon[] vanilla, ModelPart.Polygon[] walls) {
		super(u, v, x, y, z, width, height, depth, grow, grow, grow, mirror, textureWidth, textureHeight, kept);
		int slot = 0;
		for (int index = 0; index < POLYGON_ORDER.length; index++) {
			if (kept.contains(POLYGON_ORDER[index])) polygons[slot++] = vanilla[index];
		}
		this.walls = walls;
	}

	/**
	 * {@code cube} (built from exactly these arguments, with all six faces in vanilla order and any per-face UV
	 * overrides already applied) as an extruded plate when it is one, else {@code cube} itself.
	 */
	static ModelPart.Cube extrude(ModelPart.Cube cube, int u, int v, float x, float y, float z,
			float width, float height, float depth, float grow, boolean mirror, int textureWidth, int textureHeight,
			DynamicPlateExtrusion.Texels texels) {
		if (texels == null || cube.polygons.length != POLYGON_ORDER.length) return cube;
		List<DynamicPlateExtrusion.Face<Integer>> faces = new ArrayList<>(6);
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
		DynamicPlateExtrusion.Plate<Integer> plate = DynamicPlateExtrusion.extrude(faces);
		if (plate == null) return cube;
		Set<Direction> kept = EnumSet.noneOf(Direction.class);
		for (DynamicPlateExtrusion.Face<Integer> face : plate.kept()) kept.add(POLYGON_ORDER[face.tag()]);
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
		return new DynamicPlateCube(u, v, x, y, z, width, height, depth, grow, mirror, textureWidth, textureHeight,
				kept, cube.polygons, walls);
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
