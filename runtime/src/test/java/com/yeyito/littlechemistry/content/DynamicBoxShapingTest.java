package com.yeyito.littlechemistry.content;

import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DynamicBoxShapingTest {
	private static final int CLOTH = 0xFF2E5B2E;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static List<DynamicRigMesh.Quad> bake(List<DynamicRigCube> cubes, DynamicPlateExtrusion.Texels skin) {
		DynamicRig rig = new DynamicRig(List.of(new DynamicRigBone("part", null, 0, 0, 0, 0, 0, 0, cubes)));
		DynamicRigPose pose = DynamicRigPose.compile(rig, DynamicRigSource.ENTITY);
		float[] buffer = pose.newPose();
		pose.evaluate(null, buffer);
		return DynamicRigMesh.bake(pose, buffer, skin.width(), skin.height(), anchor -> null, skin);
	}

	/** A 4x12x4 arm at box UV (0,0) on a 32x16 skin: sides painted on their top {@code sideRows} rows, caps solid. */
	private static DynamicPlateExtrusion.Texels sleeve(int sideRows) {
		int[] argb = new int[32 * 16];
		for (int u = 4; u < 12; u++) for (int v = 0; v < 4; v++) argb[v * 32 + u] = CLOTH; // top + bottom caps
		for (int u = 0; u < 16; u++) for (int v = 4; v < 4 + sideRows; v++) argb[v * 32 + u] = CLOTH;
		return new DynamicPlateExtrusion.Texels(32, 16, argb);
	}

	@Test
	void shortSleeveHidesOnlyItsDetachedEndCap() {
		List<DynamicRigMesh.Quad> quads = bake(List.of(new DynamicRigCube(0, 0, 0, 4, 12, 4, 0, 0)), sleeve(6));
		assertEquals(5, quads.size());
		// Model space has y down: BOTTOM is the cap at y=12, twelve pixels below the painted sleeve.
		assertTrue(quads.stream().noneMatch(quad -> quad.face() == DynamicRigFace.BOTTOM));
		// Painted to the edge, as vanilla armor is: every face stays.
		assertEquals(6, bake(List.of(new DynamicRigCube(0, 0, 0, 4, 12, 4, 0, 0)), sleeve(12)).size());
	}

	@Test
	void capsOnSpritesWheelsAndBareBoxesStay() {
		// A cube with a margin sprite on every face (an apple shown on each side): nothing is a cap.
		int[] apple = new int[32 * 16];
		for (int face = 0; face < 6; face++) {
			int u0 = face < 2 ? 4 + face * 4 : (face - 2) * 4;
			int v0 = face < 2 ? 0 : 4;
			for (int v = 1; v < 3; v++) for (int u = 1; u < 3; u++) apple[(v0 + v) * 32 + u0 + u] = CLOTH;
			apple[v0 * 32 + u0 + 1] = CLOTH; // the stem reaches one edge
		}
		assertEquals(6, bake(List.of(new DynamicRigCube(0, 0, 0, 4, 4, 4, 0, 0)),
				new DynamicPlateExtrusion.Texels(32, 16, apple)).size());
		// Only the cap painted, sides bare: nothing around it to float away from.
		int[] capOnly = new int[32 * 16];
		for (int u = 4; u < 12; u++) for (int v = 0; v < 4; v++) capOnly[v * 32 + u] = CLOTH;
		assertEquals(6, bake(List.of(new DynamicRigCube(0, 0, 0, 4, 12, 4, 0, 0)),
				new DynamicPlateExtrusion.Texels(32, 16, capOnly)).size());
		// The fire engines' wheels: a 1-wide element whose broad faces show a disc reaching every edge and whose rims
		// sample a strip of the disc's top row that stops short of its ends. The discs are broad faces, never caps.
		int[] disc = new int[256];
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
			int dx = 2 * x - 15, dy = 2 * y - 15;
			if (dx * dx + dy * dy <= 17 * 17) disc[y * 16 + x] = CLOTH;
		}
		DynamicTextureSpec wheel = DynamicTextureSpec.fromArgb(16, 16, disc);
		DynamicBlockUv rim = new DynamicBlockUv(3, 0, 13, 1);
		DynamicBlockUv whole = new DynamicBlockUv(0, 0, 16, 16);
		DynamicBlockModelElement element = new DynamicBlockModelElement(2, 0, 3, 3, 6, 7, false, Map.of(
				Direction.DOWN, new DynamicBlockModelFace("wheel", rim), Direction.UP, new DynamicBlockModelFace("wheel", rim),
				Direction.NORTH, new DynamicBlockModelFace("wheel", rim), Direction.SOUTH, new DynamicBlockModelFace("wheel", rim),
				Direction.WEST, new DynamicBlockModelFace("wheel", whole), Direction.EAST, new DynamicBlockModelFace("wheel", whole)));
		// One pixel thick with transparent corners, it is drawn as a plate: both discs stay, walls replace the rims.
		var shaped = DynamicElementPlates.plate(element, id -> wheel);
		assertNotNull(shaped);
		assertEquals(List.of(Direction.WEST, Direction.EAST), shaped.kept().stream().map(face -> face.tag()).toList());
	}

	@Test
	void zeroThicknessSidesPartAlongTheirOwnNormals() {
		int[] argb = new int[16 * 8];
		Arrays.fill(argb, CLOTH);
		List<DynamicRigMesh.Quad> quads = bake(List.of(new DynamicRigCube(0, 0, 2, 4, 4, 0, 0, 0)),
				new DynamicPlateExtrusion.Texels(16, 8, argb));
		DynamicRigMesh.Quad front = face(quads, DynamicRigFace.FRONT);
		DynamicRigMesh.Quad back = face(quads, DynamicRigFace.BACK);
		float half = DynamicBoxShaping.MIN_SEPARATION / 2;
		for (int corner = 0; corner < 4; corner++) {
			// FRONT faces north (-z), BACK south (+z): each moves out its own way.
			assertEquals(2 - half, front.positions()[corner * 3 + 2], 1e-6);
			assertEquals(2 + half, back.positions()[corner * 3 + 2], 1e-6);
		}
		assertTrue(front.normal()[2] < 0 && back.normal()[2] > 0);
		// Anything at least MIN_SEPARATION thick keeps its exact geometry.
		DynamicRigMesh.Quad thick = face(bake(List.of(new DynamicRigCube(0, 0, 2, 4, 4, 0.5F, 0, 0)),
				new DynamicPlateExtrusion.Texels(16, 8, argb)), DynamicRigFace.FRONT);
		assertEquals(2, thick.positions()[2], 1e-6);
	}

	@Test
	void elementPlanesPartToo() {
		DynamicTextureSpec solid = DynamicTextureSpec.fromArgb(16, 16, filled(256));
		DynamicBlockModelElement plane = new DynamicBlockModelElement(0, 0, 8, 16, 16, 8.01F, false, Map.of(
				Direction.NORTH, new DynamicBlockModelFace("leaf", null),
				Direction.SOUTH, new DynamicBlockModelFace("leaf", null)));
		var shaped = DynamicElementPlates.plate(plane, id -> solid);
		assertNotNull(shaped);
		assertEquals(2, shaped.kept().size());
		for (var face : shaped.kept()) {
			// 0.01 thick: each side moves out by half the shortfall, leaving them MIN_SEPARATION apart.
			float push = (DynamicBoxShaping.MIN_SEPARATION - 0.01F) / 2;
			float expected = face.tag() == Direction.NORTH ? 8 - push : 8.01F + push;
			for (int corner = 0; corner < 4; corner++) assertEquals(expected, face.positions()[corner * 3 + 2], 1e-5);
		}
	}

	@Test
	void flushBoxesLiftOverTheFaceTheyLieIn() {
		float[] hull = {0, 0, 0, 10, 10, 10};
		float[] decal = {2, 2, 0, 4, 4, 1}; // its front lies in the hull's front plane, inside it
		float[] stud = {2.5F, 2.5F, 0, 3, 3, 0.5F}; // on the decal's front, and the hull's
		float[] beside = {10, 0, 0, 12, 2, 2}; // shares the front plane but no area with the hull
		float[] lifts = DynamicBoxShaping.flushLifts(List.of(hull, decal, stud, beside));
		assertArrayEquals(new float[] {0, DynamicBoxShaping.FLUSH_LIFT, 2 * DynamicBoxShaping.FLUSH_LIFT, 0}, lifts, 1e-6F);
		// Through a rig: the decal cube is grown by the lift, so its front draws in front of the hull's.
		int[] argb = new int[64 * 32];
		Arrays.fill(argb, CLOTH);
		List<DynamicRigCube> cubes = List.of(new DynamicRigCube(0, 0, 0, 10, 10, 10, 0, 0),
				new DynamicRigCube(2, 2, 0, 2, 2, 1, 40, 0));
		assertEquals(DynamicBoxShaping.FLUSH_LIFT, DynamicRigCube.liftedFlush(cubes).get(1).inflate(), 1e-6);
		float front = DynamicRigMesh.bounds(bake(cubes, new DynamicPlateExtrusion.Texels(64, 32, argb)))[2];
		assertEquals(-DynamicBoxShaping.FLUSH_LIFT, front, 1e-6);
	}

	private static int[] filled(int count) {
		int[] argb = new int[count];
		Arrays.fill(argb, CLOTH);
		return argb;
	}

	private static DynamicRigMesh.Quad face(List<DynamicRigMesh.Quad> quads, DynamicRigFace face) {
		return quads.stream().filter(quad -> quad.face() == face).findFirst().orElseThrow();
	}
}
