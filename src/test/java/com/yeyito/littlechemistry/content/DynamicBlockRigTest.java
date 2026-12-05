package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentApi;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Rarity;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class DynamicBlockRigTest {
	private static final String HASH = "a".repeat(64);

	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	/** A water wheel on an axle along x through the cell's centre, a paddle box and a lid hinged at the back top. */
	public static DynamicBlockRig wheel() throws Exception {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("wheel", null).pivot(0, 8, 0).texOffs(0, 0).addBox(-1, -7, -7, 2, 14, 14)
				.texOffs(0, 28).addBox(-6, -1, -1, 12, 2, 2);
		rig.bone("lid", null).pivot(0, 1, 7).texOffs(32, 0).addBox(-7, -1, -14, 14, 1, 14);
		rig.rotate("wheel", "time * 90 + spin.flow * 360", null, null).state("flow");
		rig.rotate("lid", "state.open * -80", null, null).state("open");
		rig.move("lid", null, "sin(time * 360 + seed * 360) * powered", null);
		return GeneratedContentApi.blockRig(rig.build(), skin()).withEase("open", 0.5F).withEase("flow", 2)
				.withGlowingBones("lid");
	}

	static DynamicTextureSpec skin() {
		int[] pixels = new int[128 * 32];
		for (int index = 0; index < pixels.length; index++) pixels[index] = (index % 3) == 0 ? 0xFF6A4A2A : 0xFF8A6A3A;
		return DynamicTextureSpec.fromArgb(128, 32, pixels);
	}

	static DynamicBlockModel model(DynamicBlockRig rig) {
		DynamicBlockModelElement base = new DynamicBlockModelElement(0, 0, 0, 16, 2, 16, true, faces("wood"));
		return new DynamicBlockModel(List.of(new DynamicBlockTexture("wood", HASH, texture())), "wood", faces("wood"),
				List.of(base)).withRig(rig);
	}

	static DynamicContentDefinition definition(DynamicBlockModel model, DynamicBlockAssembly assembly) {
		DynamicBlockProperties block = new DynamicBlockProperties(
				DynamicMaterial.WOOD, 2.0F, DynamicTool.AXE, false, DynamicBlockShape.CUSTOM,
				true, Rarity.COMMON, 0, 0, 0, false, List.of(), DynamicBlockDrops.DEFAULT, assembly);
		return new DynamicContentDefinition(DynamicContentType.BLOCK, "water_wheel", "Water Wheel", 1L, HASH,
				texture(), null, null, block, null, null, DynamicBehaviorSource.completeLegacySource(null), model);
	}

	@Test
	void rigRoundTripsThroughTheCatalogWithItsSkinEaseAndGlow() throws Exception {
		DynamicBlockRig rig = wheel();
		DynamicContentDefinition definition = definition(model(rig), null);
		DynamicContentDefinition decoded = DynamicContentJson.decode(
				DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(definition))).definitions().getFirst();
		DynamicBlockRig back = decoded.blockModel().rig();
		assertNotNull(back);
		assertEquals(rig.rig(), back.rig());
		assertEquals(rig.skin(), back.skin());
		assertEquals(0.5F, back.ease("open"));
		assertEquals(2F, back.ease("flow"));
		assertEquals(List.of("lid"), back.glowingBones());
		assertTrue(decoded.renderTextureHashes().contains(rig.skin().hash()), "the skin loads with the block's textures");
		assertFalse(decoded.blockModel().referencedTextureIds().contains("rig"), "the skin is not a static face");
	}

	@Test
	void rigSpaceMapsOntoElementPixels() throws Exception {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		// A 2x4x2 post standing on the floor at element x 1..3 (rig x 5..7), z 12..14 (rig z 4..6).
		rig.bone("post", null).pivot(0, 16, 0).texOffs(0, 0).addBox(5, -4, 4, 2, 4, 2);
		DynamicBlockRig built = GeneratedContentApi.blockRig(rig.build(), skin());
		float[] bounds = built.restElementBounds();
		assertArrayEquals(new float[] {1, 0, 12, 3, 4, 14}, bounds, 1e-4F);
	}

	@Test
	void limitsAreEnforcedWithActionableMessages() throws Exception {
		DynamicRigBuilder far = new DynamicRigBuilder();
		far.bone("arm", null).pivot(0, 8, 0).texOffs(0, 0).addBox(-1, -1, -40, 2, 2, 2);
		DynamicBlockRig tooFar = GeneratedContentApi.blockRig(far.build(), skin());
		IllegalArgumentException outside = assertThrows(IllegalArgumentException.class,
				() -> definition(model(tooFar), null));
		assertTrue(outside.getMessage().contains("reserved cells plus one block"), outside.getMessage());

		DynamicRigBuilder walk = new DynamicRigBuilder();
		walk.bone("b", null).texOffs(0, 0).addBox(0, 0, 0, 1, 1, 1);
		walk.rotate("b", "walk * 10", null, null);
		IllegalArgumentException source = assertThrows(IllegalArgumentException.class,
				() -> GeneratedContentApi.blockRig(walk.build(), skin()));
		assertTrue(source.getMessage().contains("player_distance"), source.getMessage());

		assertThrows(IllegalArgumentException.class, () -> wheel().withEase("missing", 1));
		assertThrows(IllegalArgumentException.class, () -> wheel().withEase("open", -1));
		assertThrows(IllegalArgumentException.class, () -> wheel().withGlowingBones("missing"));
		DynamicRigBuilder many = new DynamicRigBuilder();
		DynamicRigBuilder.Bone bone = many.bone("b", null);
		for (int index = 0; index <= DynamicBlockRig.MAX_CUBES; index++) bone.texOffs(0, 0).addBox(0, 0, 0, 1, 1, 1);
		assertThrows(IllegalArgumentException.class, () -> GeneratedContentApi.blockRig(many.build(), skin()));
	}

	@Test
	void spinIsABlockSourceOnly() throws Exception {
		DynamicRigBuilder held = new DynamicRigBuilder();
		held.bone("b", null).pivot(8, 8, 8).texOffs(0, 0).addBox(-1, -1, -1, 2, 2, 2);
		held.rotate("b", "spin.speed * 360", null, null).state("speed");
		assertThrows(IllegalArgumentException.class, () -> GeneratedContentApi.heldModel(held.build(), skin()));
		DynamicRigPose pose = DynamicRigPose.compile(wheel().rig(), DynamicRigSource.BLOCK);
		assertEquals(DynamicRigSource.COUNT + 4, pose.sourceCount());
	}

	@Test
	void assemblyRigsMayOverhangTheirWholeFootprint() throws Exception {
		DynamicRigBuilder sails = new DynamicRigBuilder();
		// Sails turning about z on a hub three blocks up (rig y = 16 - 40 = -24): 40 pixels across.
		sails.bone("hub", null).pivot(0, -24, -9).texOffs(0, 0).addBox(-20, -2, -1, 40, 4, 1)
				.texOffs(0, 6).addBox(-2, -20, -1, 4, 40, 1);
		sails.rotate("hub", null, null, "time * 45");
		DynamicBlockRig rig = GeneratedContentApi.blockRig(sails.build(), DynamicTextureSpec.fromArgb(128, 64,
				new int[128 * 64]));
		DynamicBlockModelElement tower = new DynamicBlockModelElement(4, 0, 4, 12, 16, 12, true, faces("wood"));
		List<DynamicBlockAssemblyCell> cells = List.of(new DynamicBlockAssemblyCell(0, 0, 0, List.of(tower)),
				new DynamicBlockAssemblyCell(0, 1, 0, List.of(tower)), new DynamicBlockAssemblyCell(0, 2, 0, List.of(tower)),
				new DynamicBlockAssemblyCell(0, 3, 0, List.of(tower)));
		DynamicBlockAssembly assembly = new DynamicBlockAssembly(List.of(new DynamicBlockAssemblyVariant("built", cells)));
		DynamicBlockModel model = new DynamicBlockModel(List.of(new DynamicBlockTexture("wood", HASH, texture())), "wood",
				faces("wood"), List.of(tower)).withRig(rig);
		assertDoesNotThrow(() -> definition(model, assembly));
		assertThrows(IllegalArgumentException.class, () -> definition(model, null), "one cell cannot hold 4-block sails");
	}

	@Test
	void motionEasesNewTargetsAndIntegratesSpin() throws Exception {
		DynamicBlockRigMotion motion = new DynamicBlockRigMotion(wheel());
		// States in declaration order: flow (2 s ease), open (0.5 s ease).
		motion.target(new double[] {1, 1}, 10);
		motion.advance(10);
		assertEquals(1, motion.shown(1), "a block's first values show at once");
		motion.target(new double[] {1, 0}, 11);
		motion.advance(11.25);
		assertEquals(0.5, motion.shown(1), 1e-9, "halfway through a 0.5 s ease");
		assertTrue(motion.moving(11.25));
		motion.advance(11.6);
		assertEquals(0, motion.shown(1), 1e-9);
		assertFalse(motion.moving(11.6));
		double before = motion.spin(0);
		motion.advance(11.9);
		assertEquals(before + 0.3, motion.spin(0), 1e-9, "spin integrates flow 1 over 0.3 s");
		motion.target(new double[] {0, 0}, 12);
		motion.advance(12.2);
		double slowing = motion.spin(0) - before;
		assertTrue(slowing > 0.3 && slowing < 0.6, "the wheel slows instead of stopping dead: " + slowing);
		motion.advance(60);
		assertTrue(motion.spin(0) - before < 2, "a long pause integrates at most half a second");
		double[] sources = new double[DynamicRigSource.COUNT + 4];
		motion.write(sources, DynamicRigSource.COUNT);
		assertEquals(motion.spin(0), sources[DynamicRigSource.COUNT + 2]);
		assertEquals(1, DynamicBlockRigMotion.parse("true"));
		assertEquals(0.25, DynamicBlockRigMotion.parse("0.25"));
		assertEquals(0, DynamicBlockRigMotion.parse("NaN"));
		assertEquals(0, DynamicBlockRigMotion.parse("open"));
	}

	@Test
	void largeTimesKeepRotationsPrecise() throws Exception {
		DynamicRigPose pose = DynamicRigPose.compile(wheel().rig(), DynamicRigSource.BLOCK);
		double[] sources = pose.newSources();
		float[] buffer = pose.newPose();
		// Two hours of world time: time * 90 is 648000 degrees, which a float holds to 1/16 degree only after reduction.
		sources[DynamicRigSource.TIME.slot()] = 7200.5;
		pose.evaluate(sources, buffer);
		int wheel = pose.bones().indexOf(pose.rig().bone("wheel"));
		assertEquals(Math.toRadians(45), buffer[wheel * DynamicRigPose.STRIDE + 3], 1e-5);
	}

	static EnumMap<Direction, DynamicBlockModelFace> faces(String texture) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace(texture, null));
		return faces;
	}

	static DynamicTextureSpec texture() {
		return new DynamicTextureSpec(List.of("00000000", "805020FF"),
				java.util.Collections.nCopies(16, "1111111111111111"));
	}
}
