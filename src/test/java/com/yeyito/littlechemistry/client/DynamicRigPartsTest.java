package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yeyito.littlechemistry.content.DynamicRig;
import com.yeyito.littlechemistry.content.DynamicRigBuilder;
import com.yeyito.littlechemistry.content.DynamicRigFace;
import com.yeyito.littlechemistry.content.DynamicRigMesh;
import com.yeyito.littlechemistry.content.DynamicRigSource;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The side-independent bake must equal what vanilla ModelParts render, vertex for vertex. */
final class DynamicRigPartsTest {
	private static DynamicRig rig() {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("hull", null).pivot(0, 18, 0).rotation(4, 10, 0)
				.texOffs(0, 0).addBox(-6, -4, -16, 12, 8, 32)
				.texOffs(0, 40).inflate(0.5F).addBox(-2, -7, -6, 4, 3, 8)
				.face(DynamicRigFace.FRONT, 100, 0, 110, 6).face(DynamicRigFace.TOP, 120, 10, 110, 0).addBox(-3, -2, -18, 6, 4, 2);
		rig.bone("left_wing", "hull").pivot(6, 0, 0).rotation(0, -20, 5)
				.texOffs(88, 0).addBox(0, -0.5F, -6, 24, 1, 12);
		rig.bone("right_wing", "hull").pivot(-6, 0, 0).rotation(0, 20, -5)
				.texOffs(88, 0).mirror().addBox(-24, -0.5F, -6, 24, 1, 12)
				.face(DynamicRigFace.BOTTOM, 0, 60, 24, 72).addBox(-10, 0.5F, -2, 4, 0, 4);
		rig.bone("prop", "hull").pivot(0, 0, -18).texOffs(0, 80).addBox(-8, -1, -0.5F, 16, 2, 1);
		rig.rotate("prop", null, null, "time * 1440").move("hull", null, "sin(time * 90) * 2", null);
		return rig.build();
	}

	@Test
	void bakeMatchesVanillaModelPartsAtRestAndMidAnimation() {
		DynamicRig rig = rig();
		rig.validateForEntity(256, 256);
		DynamicRigParts parts = DynamicRigParts.build(rig, DynamicRigSource.ENTITY, 256, 256, null);
		for (double time : new double[] {0, 0.37}) {
			double[] sources = parts.pose.newSources();
			sources[DynamicRigSource.TIME.slot()] = time;
			parts.apply(sources);
			float[] pose = parts.pose.newPose();
			parts.pose.evaluate(sources, pose);
			List<float[]> expected = new ArrayList<>();
			for (DynamicRigMesh.Quad quad : DynamicRigMesh.bake(parts.pose, pose, 256, 256, anchor -> null)) {
				for (int vertex = 0; vertex < 4; vertex++) {
					expected.add(new float[] {quad.positions()[vertex * 3] / 16, quad.positions()[vertex * 3 + 1] / 16,
							quad.positions()[vertex * 3 + 2] / 16, quad.uvs()[vertex * 2], quad.uvs()[vertex * 2 + 1]});
				}
			}
			List<float[]> actual = new ArrayList<>();
			parts.root().visit(new PoseStack(), (posed, path, index, cube) -> {
				for (ModelPart.Polygon polygon : cube.polygons) {
					for (ModelPart.Vertex vertex : polygon.vertices()) {
						Vector3f position = posed.pose().transformPosition(vertex.worldX(), vertex.worldY(), vertex.worldZ(), new Vector3f());
						actual.add(new float[] {position.x, position.y, position.z, vertex.u(), vertex.v()});
					}
				}
			});
			assertEquals(expected.size(), actual.size());
			// ModelPart.visit walks children depth-first per part like the bake's parent-first order.
			for (int index = 0; index < expected.size(); index++) {
				for (int component = 0; component < 5; component++) {
					assertEquals(expected.get(index)[component], actual.get(index)[component], 1e-4,
							"vertex " + index + " component " + component + " at time " + time);
				}
			}
		}
	}

	/** Thin cut-out cubes: the extruded ModelParts equal the side-independent bake, walls included, vertex for vertex. */
	@Test
	void extrudedPlatesMatchTheBake() {
		int[] argb = new int[256 * 256];
		java.util.Random random = new java.util.Random(7);
		for (int index = 0; index < argb.length; index++) argb[index] = random.nextInt(3) == 0 ? 0 : 0xFF000000 | random.nextInt();
		var skin = new com.yeyito.littlechemistry.content.DynamicPlateExtrusion.Texels(256, 256, argb);
		DynamicRig rig = rig();
		DynamicRigParts parts = DynamicRigParts.build(rig, DynamicRigSource.ENTITY, 256, 256, skin);
		double[] sources = parts.pose.newSources();
		sources[DynamicRigSource.TIME.slot()] = 0.37;
		parts.apply(sources);
		float[] pose = parts.pose.newPose();
		parts.pose.evaluate(sources, pose);
		List<float[]> expected = new ArrayList<>();
		for (DynamicRigMesh.Quad quad : DynamicRigMesh.bake(parts.pose, pose, 256, 256, anchor -> null, skin)) {
			for (int vertex = 0; vertex < 4; vertex++) {
				expected.add(new float[] {quad.positions()[vertex * 3] / 16, quad.positions()[vertex * 3 + 1] / 16,
						quad.positions()[vertex * 3 + 2] / 16, quad.uvs()[vertex * 2], quad.uvs()[vertex * 2 + 1],
						quad.normal()[0], quad.normal()[1], quad.normal()[2]});
			}
		}
		List<float[]> actual = new ArrayList<>();
		int[] plates = {0};
		parts.root().visit(new PoseStack(), (posed, path, index, cube) -> {
			List<ModelPart.Polygon> polygons = cube instanceof DynamicPlateCube plate ? plate.allPolygons() : List.of(cube.polygons);
			if (cube instanceof DynamicPlateCube) plates[0]++;
			for (ModelPart.Polygon polygon : polygons) {
				Vector3f normal = posed.transformNormal(polygon.normal(), new Vector3f());
				for (ModelPart.Vertex vertex : polygon.vertices()) {
					Vector3f position = posed.pose().transformPosition(vertex.worldX(), vertex.worldY(), vertex.worldZ(), new Vector3f());
					actual.add(new float[] {position.x, position.y, position.z, vertex.u(), vertex.v(),
							normal.x, normal.y, normal.z});
				}
			}
		});
		// The two wings and the propeller are one pixel thick; the random paint may shape more boxes (a floating cap).
		assertTrue(plates[0] >= 3, "shaped cubes " + plates[0]);
		assertEquals(expected.size(), actual.size());
		for (int index = 0; index < expected.size(); index++) {
			for (int component = 0; component < 8; component++) {
				assertEquals(expected.get(index)[component], actual.get(index)[component], 1e-4,
						"vertex " + index + " component " + component);
			}
		}
	}

	@Test
	void zeroScaleHidesABone() {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("flame", null).texOffs(0, 0).addBox(0, 0, 0, 1, 1, 1);
		rig.scale("flame", "state.on", "state.on", "state.on").state("on");
		DynamicRigParts parts = DynamicRigParts.build(rig.build(), DynamicRigSource.ENTITY, 16, 16, null);
		parts.apply(parts.pose.newSources());
		assertFalse(parts.parts[0].visible);
	}
}
