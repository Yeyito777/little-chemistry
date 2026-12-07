package com.yeyito.littlechemistry.content;

import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DynamicPlateExtrusionTest {
	private static final int CLEAR = 0x00000000;
	private static final int LEAF = 0xFF2E8B2E;
	private static final int FRAME = 0xFF5A3A1E;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	/**
	 * A 4x4x1 plate at box UV (0,0) on a 16x8 skin: front (1..5, 1..5) and back (6..10, 1..5) show the same 2x2 leaf in
	 * the middle; every narrow side is painted solid {@link #FRAME}, as the AI did on the oakwing wings.
	 */
	private static DynamicPlateExtrusion.Texels leafSkin(boolean framedSides) {
		int[] argb = new int[16 * 8];
		java.util.Arrays.fill(argb, CLEAR);
		if (framedSides) {
			for (int u = 1; u < 9; u++) argb[u] = FRAME; // top + bottom strips (row 0)
			for (int v = 1; v < 5; v++) {
				argb[v * 16] = FRAME; // right side column
				argb[v * 16 + 5] = FRAME; // left side column
			}
		}
		for (int v = 2; v < 4; v++) {
			for (int u = 2; u < 4; u++) {
				argb[v * 16 + u] = LEAF;
				argb[v * 16 + u + 5] = LEAF;
			}
		}
		return new DynamicPlateExtrusion.Texels(16, 8, argb);
	}

	private static List<DynamicRigMesh.Quad> bake(DynamicRigCube cube, DynamicPlateExtrusion.Texels skin) {
		DynamicRig rig = new DynamicRig(List.of(new DynamicRigBone("plate", null, 0, 0, 0, 0, 0, 0, List.of(cube))));
		DynamicRigPose pose = DynamicRigPose.compile(rig, DynamicRigSource.ENTITY);
		float[] buffer = pose.newPose();
		pose.evaluate(null, buffer);
		return DynamicRigMesh.bake(pose, buffer, skin.width(), skin.height(), anchor -> null, skin);
	}

	@Test
	void cutOutPlateKeepsBroadFacesAndWallsOnlyTheSilhouette() {
		List<DynamicRigMesh.Quad> quads = bake(new DynamicRigCube(0, 0, 0, 4, 4, 1, 0, 0), leafSkin(true));
		// Front and back, then the 2x2 leaf's eight edge walls; none of the four solid side strips survive.
		assertEquals(2 + 8, quads.size());
		assertEquals(DynamicRigFace.FRONT, quads.get(0).face());
		assertEquals(DynamicRigFace.BACK, quads.get(1).face());
		for (DynamicRigMesh.Quad wall : quads.subList(2, quads.size())) {
			float[] bounds = DynamicRigMesh.bounds(List.of(wall));
			// Every wall lies on the leaf's outline (x or y in 1..3), never on the box bounds 0 or 4.
			assertTrue(bounds[0] >= 1 && bounds[3] <= 3 && bounds[1] >= 1 && bounds[4] <= 3, java.util.Arrays.toString(bounds));
			assertEquals(0, bounds[2], 1e-6);
			assertEquals(1, bounds[5], 1e-6);
			assertWoundOutward(wall);
			// Interior walls take the leaf texel they border.
			int texel = sample(leafSkin(true), wall.uvs()[0], wall.uvs()[1]);
			assertEquals(LEAF, texel);
		}
	}

	@Test
	void boundaryWallsKeepTheAuthoredSideColourWhereTheShapeReachesTheBounds() {
		DynamicPlateExtrusion.Texels skin = leafSkin(true);
		int[] argb = skin.argb().clone();
		// Fill the front/back's whole top row: the plate's top edge now reaches the box bounds.
		for (int u = 1; u < 5; u++) argb[16 + u] = LEAF;
		for (int u = 6; u < 10; u++) argb[16 + u] = LEAF;
		skin = new DynamicPlateExtrusion.Texels(16, 8, argb);
		List<DynamicRigMesh.Quad> quads = bake(new DynamicRigCube(0, 0, 0, 4, 4, 1, 0, 0), skin);
		int framed = 0;
		for (DynamicRigMesh.Quad wall : quads.subList(2, quads.size())) {
			float[] bounds = DynamicRigMesh.bounds(List.of(wall));
			if (bounds[1] == 0 && bounds[4] == 0) {
				assertEquals(DynamicRigFace.TOP, wall.face());
				assertEquals(FRAME, sample(skin, wall.uvs()[0], wall.uvs()[1]));
				framed++;
			}
		}
		assertEquals(4, framed);
	}

	@Test
	void transparentSideStripsFallBackToTheBorderingTexel() {
		DynamicPlateExtrusion.Texels skin = leafSkin(false);
		int[] argb = skin.argb().clone();
		for (int u = 1; u < 5; u++) argb[16 + u] = LEAF;
		skin = new DynamicPlateExtrusion.Texels(16, 8, argb);
		List<DynamicRigMesh.Quad> quads = bake(new DynamicRigCube(0, 0, 0, 4, 4, 1, 0, 0), skin);
		for (DynamicRigMesh.Quad wall : quads.subList(2, quads.size())) {
			assertEquals(LEAF, sample(skin, wall.uvs()[0], wall.uvs()[1]));
		}
	}

	@Test
	void opaqueOrThickBoxesAreLeftAlone() {
		int[] solid = new int[16 * 8];
		java.util.Arrays.fill(solid, LEAF);
		assertEquals(6, bake(new DynamicRigCube(0, 0, 0, 4, 4, 1, 0, 0),
				new DynamicPlateExtrusion.Texels(16, 8, solid)).size());
		// Two pixels thick: a box, however its faces are painted.
		assertEquals(6, bake(new DynamicRigCube(0, 0, 0, 4, 4, 2, 0, 0), new DynamicPlateExtrusion.Texels(32, 16,
				new int[32 * 16])).size());
	}

	@Test
	void mirroredAndRotatedPlatesStayWoundOutward() {
		DynamicRigCube mirrored = new DynamicRigCube(-4, 0, 0, 4, 4, 1, 0, 0, 0, true, Map.of());
		List<DynamicRigMesh.Quad> quads = bake(mirrored, leafSkin(true));
		assertEquals(10, quads.size());
		for (DynamicRigMesh.Quad wall : quads.subList(2, quads.size())) assertWoundOutward(wall);
		// A plate thin along Y (the ornithopter's wings): 4 wide, 1 tall, 4 deep. Its top and bottom are the broad faces.
		int[] argb = new int[16 * 8];
		// Box UV top face of a 4x1x4 cube at (0,0) spans texels (4..8, 0..4); paint a 2x2 patch in it.
		for (int v = 1; v < 3; v++) for (int u = 5; u < 7; u++) argb[v * 16 + u] = LEAF;
		quads = bake(new DynamicRigCube(0, 0, 0, 4, 1, 4, 0, 0), new DynamicPlateExtrusion.Texels(16, 8, argb));
		assertEquals(DynamicRigFace.TOP, quads.get(0).face());
		assertEquals(DynamicRigFace.BOTTOM, quads.get(1).face());
		assertEquals(2 + 8, quads.size());
		for (DynamicRigMesh.Quad wall : quads.subList(2, quads.size())) {
			assertWoundOutward(wall);
			assertEquals(0, wall.normal()[1], 1e-6);
		}
	}

	@Test
	void elementPlatesFollowTheirOwnTextures() {
		DynamicTextureSpec ring = DynamicTextureSpec.fromArgb(16, 16, ring());
		DynamicBlockModelElement element = new DynamicBlockModelElement(0, 0, 7.5F, 16, 16, 8.5F, false, Map.of(
				Direction.NORTH, new DynamicBlockModelFace("wheel", null),
				Direction.SOUTH, new DynamicBlockModelFace("wheel", null),
				Direction.EAST, new DynamicBlockModelFace("wheel", null),
				Direction.UP, new DynamicBlockModelFace("wheel", null)));
		var plate = DynamicElementPlates.plate(element, id -> id.equals("wheel") ? ring : null);
		assertNotNull(plate);
		assertEquals(2, plate.kept().size());
		// A 1-texel ring 10 texels across: 40 outer + 32 inner edges.
		assertEquals(72, plate.walls().size());
		for (var wall : plate.walls()) {
			float[] p = wall.positions();
			for (int corner = 0; corner < 4; corner++) assertTrue(p[corner * 3] >= 3 && p[corner * 3] <= 13);
		}
		DynamicBlockModelElement thick = new DynamicBlockModelElement(0, 0, 6, 16, 16, 10, false, element.faces());
		assertNull(DynamicElementPlates.plate(thick, id -> ring));
	}

	private static int[] ring() {
		int[] argb = new int[256];
		for (int y = 3; y < 13; y++) {
			for (int x = 3; x < 13; x++) {
				if (x == 3 || x == 12 || y == 3 || y == 12) argb[y * 16 + x] = LEAF;
			}
		}
		return argb;
	}

	private static int sample(DynamicPlateExtrusion.Texels skin, float u, float v) {
		return skin.argb()[(int) Math.floor(v * skin.height()) * skin.width() + (int) Math.floor(u * skin.width())];
	}

	/** Vanilla's convention: (c1-c0) x (c3-c0) along the outward normal. */
	private static void assertWoundOutward(DynamicRigMesh.Quad quad) {
		float[] c = quad.positions();
		float ax = c[3] - c[0], ay = c[4] - c[1], az = c[5] - c[2];
		float bx = c[9] - c[0], by = c[10] - c[1], bz = c[11] - c[2];
		float[] n = quad.normal();
		float dot = (ay * bz - az * by) * n[0] + (az * bx - ax * bz) * n[1] + (ax * by - ay * bx) * n[2];
		assertTrue(dot > 0, "wall wound against its normal");
	}
}
