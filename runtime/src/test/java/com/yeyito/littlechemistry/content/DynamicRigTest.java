package com.yeyito.littlechemistry.content;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DynamicRigTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	static DynamicRig walker() {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("body", null).pivot(0, 12, 0).texOffs(0, 0).addBox(-4, -4, -8, 8, 8, 16);
		rig.bone("head", "body").pivot(0, -2, -8).texOffs(0, 24).addBox(-3, -3, -6, 6, 6, 6);
		rig.bone("left_leg", null).pivot(3, 16, 0).texOffs(48, 0).mirror().addBox(-1, 0, -1, 2, 8, 2);
		rig.rotate("left_leg", "cos(walk * 38) * 40 * walk_amount", null, null)
				.rotate("head", "head_pitch", "head_yaw", null)
				.state("engine_on");
		return rig.build();
	}

	@Test
	void validatesStructureWithActionableErrors() {
		DynamicRigCube cube = new DynamicRigCube(0, 0, 0, 1, 1, 1, 0, 0);
		var duplicate = assertThrows(IllegalArgumentException.class, () -> new DynamicRig(List.of(
				new DynamicRigBone("a", null, 0, 0, 0, 0, 0, 0, List.of(cube)),
				new DynamicRigBone("a", null, 0, 0, 0, 0, 0, 0, List.of()))));
		assertTrue(duplicate.getMessage().contains("Duplicate bone ID: a"));
		assertThrows(IllegalArgumentException.class, () -> new DynamicRig(List.of(
				new DynamicRigBone("a", "b", 0, 0, 0, 0, 0, 0, List.of(cube)),
				new DynamicRigBone("b", "a", 0, 0, 0, 0, 0, 0, List.of()))));
		var unknownParent = assertThrows(IllegalArgumentException.class, () -> new DynamicRig(List.of(
				new DynamicRigBone("a", "ghost", 0, 0, 0, 0, 0, 0, List.of(cube)))).validateForEntity(16, 16));
		assertTrue(unknownParent.getMessage().contains("unknown parent 'ghost'"));
		var overflow = assertThrows(IllegalArgumentException.class, () -> new DynamicRig(List.of(
				new DynamicRigBone("a", null, 0, 0, 0, 0, 0, 0, List.of(new DynamicRigCube(0, 0, 0, 8, 8, 8, 40, 0))))
		).validateForEntity(64, 64));
		assertTrue(overflow.getMessage().contains("needs 32x16 pixels"), overflow.getMessage());
		var channel = assertThrows(IllegalArgumentException.class, () -> new DynamicRig(List.of(
				new DynamicRigBone("a", null, 0, 0, 0, 0, 0, 0, List.of(cube))),
				List.of(new DynamicRigAnimation("nope", DynamicRigAnimation.Target.ROTATION, "1", null, null)), List.of()));
		assertTrue(channel.getMessage().contains("unknown bone 'nope'"));
		assertThrows(IllegalArgumentException.class, () -> new DynamicRigCube(0, 0, 0, 0, 0, 4, 0, 0));
	}

	@Test
	void armorRigsHangFromSlotAnchors() {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("tank", "body").pivot(0, 4, 3).texOffs(0, 0).addBox(-3, -4, 0, 6, 8, 4);
		rig.bone("flame", "tank").pivot(0, 4, 2).texOffs(0, 12).addBox(-1, 0, -1, 2, 4, 2);
		rig.scale("flame", "1", "gliding ? 1.5 + sin(time*2000)*0.3 : 0", "1");
		DynamicRig built = rig.build();
		built.validateForArmor(DynamicArmorSlot.CHEST, 64, 32);
		var wrongSlot = assertThrows(IllegalArgumentException.class, () -> built.validateForArmor(DynamicArmorSlot.HEAD, 64, 32));
		assertTrue(wrongSlot.getMessage().contains("(head)"), wrongSlot.getMessage());
		DynamicRigBuilder speedy = new DynamicRigBuilder();
		speedy.bone("tank", "body").texOffs(0, 0).addBox(0, 0, 0, 1, 1, 1);
		speedy.rotate("tank", "speed", null, null);
		var source = assertThrows(IllegalArgumentException.class,
				() -> speedy.build().validateForArmor(DynamicArmorSlot.CHEST, 64, 32));
		assertTrue(source.getMessage().contains("unknown source 'speed'"), source.getMessage());
	}

	@Test
	void armorRigsMayReadTheWornStacksHeldStates() {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("tank", "body").pivot(0, 4, 3).texOffs(0, 0).addBox(-3, -4, 0, 6, 8, 4);
		rig.bone("flame", "tank").pivot(0, 4, 2).texOffs(0, 12).addBox(-1, 0, -1, 2, 4, 2);
		rig.scale("flame", "1", "state.on * (1.5 + sin(time*2000)*0.3)", "1").state("on");
		DynamicRig built = rig.build();
		built.validateForArmor(DynamicArmorSlot.CHEST, 64, 32);
		assertEquals(List.of("on"), built.states());
	}

	@Test
	void jsonRoundTripIsCanonical() {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("hull", null).pivot(0, 20, 0).rotation(5, 0, 0).texOffs(0, 0).inflate(0.25F).addBox(-4, -4, -8, 8, 8, 16)
				.face(DynamicRigFace.TOP, 0, 0, 16, 16).addBox(-2, -6, -2, 4, 2, 4);
		rig.move("hull", null, "sin(time*90)", null).state("engine_on");
		DynamicRig built = rig.build();
		var encoded = DynamicRigJson.encode(built);
		DynamicRig decoded = DynamicRigJson.decode(encoded);
		assertEquals(built, decoded);
		assertEquals(encoded, DynamicRigJson.encode(decoded));
		assertTrue(!encoded.toString().contains("mirror"), "defaults are omitted");
	}

	@Test
	void boxUvMatchesTheVanillaSkinNet() {
		// Steve's head: texOffs(0,0).addBox(-4,-8,-4,8,8,8) on 64x64; its front face is the (8,8)-(16,16) square.
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("head", null).texOffs(0, 0).addBox(-4, -8, -4, 8, 8, 8);
		List<DynamicRigMesh.Quad> quads = DynamicRigMesh.bake(DynamicRigPose.compile(rig.build(), DynamicRigSource.ENTITY), 64, 64);
		Map<DynamicRigFace, float[]> rects = new java.util.EnumMap<>(DynamicRigFace.class);
		for (DynamicRigMesh.Quad quad : quads) {
			float[] uv = quad.uvs();
			float minU = Math.min(Math.min(uv[0], uv[2]), Math.min(uv[4], uv[6])) * 64;
			float maxU = Math.max(Math.max(uv[0], uv[2]), Math.max(uv[4], uv[6])) * 64;
			float minV = Math.min(Math.min(uv[1], uv[3]), Math.min(uv[5], uv[7])) * 64;
			float maxV = Math.max(Math.max(uv[1], uv[3]), Math.max(uv[5], uv[7])) * 64;
			rects.put(quad.face(), new float[] {minU, minV, maxU, maxV});
		}
		assertArrayEquals(new float[] {8, 0, 16, 8}, rects.get(DynamicRigFace.TOP));
		assertArrayEquals(new float[] {16, 0, 24, 8}, rects.get(DynamicRigFace.BOTTOM));
		assertArrayEquals(new float[] {0, 8, 8, 16}, rects.get(DynamicRigFace.RIGHT));
		assertArrayEquals(new float[] {8, 8, 16, 16}, rects.get(DynamicRigFace.FRONT));
		assertArrayEquals(new float[] {16, 8, 24, 16}, rects.get(DynamicRigFace.LEFT));
		assertArrayEquals(new float[] {24, 8, 32, 16}, rects.get(DynamicRigFace.BACK));
		// The front face sits at -Z, the visual top at -Y.
		for (DynamicRigMesh.Quad quad : quads) {
			if (quad.face() == DynamicRigFace.FRONT) for (int v = 0; v < 4; v++) assertEquals(-4, quad.positions()[v * 3 + 2]);
			if (quad.face() == DynamicRigFace.TOP) for (int v = 0; v < 4; v++) assertEquals(-8, quad.positions()[v * 3 + 1]);
		}
	}

	@Test
	void bonesInheritPivotsRotationsAndChannels() {
		DynamicRig rig = walker();
		DynamicRigPose pose = DynamicRigPose.compile(rig, DynamicRigSource.ENTITY);
		double[] sources = pose.newSources();
		sources[DynamicRigSource.HEAD_YAW.slot()] = 90;
		float[] buffer = pose.newPose();
		pose.evaluate(sources, buffer);
		List<DynamicRigMesh.Quad> quads = DynamicRigMesh.bake(pose, buffer, 64, 64, anchor -> null);
		// Head yawed 90 degrees about its pivot at body(0,12,0)+(0,-2,-8): its -6..0 Z extent now spans X.
		float[] head = DynamicRigMesh.bounds(quads.stream().filter(quad -> quad.bone().equals("head")).toList());
		assertArrayEquals(new float[] {-6, 7, -11, 0, 13, -5}, round(head));
		// Leg swing: walk such that cos = 1 and full amount rotates the leg 40 degrees about X at its hip.
		sources[DynamicRigSource.WALK_AMOUNT.slot()] = 1;
		pose.evaluate(sources, buffer);
		assertEquals(Math.toRadians(40), buffer[2 * DynamicRigPose.STRIDE + 3], 1e-6);
	}

	@Test
	void entityModelRigProfileRoundTripsThroughContentJson() throws Exception {
		var skin = new DynamicBlockTexture("skin", "a".repeat(64),
				new DynamicTextureSpec(List.of("FF0000FF"), java.util.Collections.nCopies(64, "0".repeat(64))));
		DynamicEntityModel model = DynamicEntityModel.rig(walker(), skin);
		assertTrue(model.usesRig() && !model.usesVanillaModel());
		assertEquals(List.of(skin), model.textures());
		var json = com.google.gson.JsonParser.parseString(DynamicRigJson.encode(model.rig()).toString()).getAsJsonObject();
		assertEquals(model.rig(), DynamicRigJson.decode(json));
	}

	private static float[] round(float[] values) {
		float[] result = new float[values.length];
		for (int index = 0; index < values.length; index++) result[index] = Math.round(values[index] * 1000) / 1000.0F;
		return result;
	}
}
