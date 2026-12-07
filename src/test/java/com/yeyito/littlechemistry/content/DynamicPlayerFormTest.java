package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentApi;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class DynamicPlayerFormTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	static DynamicTextureSpec skin() {
		int[] pixels = new int[32 * 32];
		for (int index = 0; index < pixels.length; index++) pixels[index] = index % 3 == 0 ? 0xFFE8E0F0 : 0xFFB8A8D0;
		return DynamicTextureSpec.fromArgb(32, 32, pixels);
	}

	/** Feathered wings folded on the back that spread while gliding, with a glowing halo over the head. */
	static DynamicPlayerForm wings() throws Exception {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("right_wing", "body").pivot(-2, 2, 2).texOffs(0, 0).addBox(-12, -2, 0, 12, 14, 1);
		rig.bone("left_wing", "body").pivot(2, 2, 2).texOffs(0, 0).mirror().addBox(0, -2, 0, 12, 14, 1);
		rig.bone("halo", "head").pivot(0, -10, 0).texOffs(0, 16).addBox(-4, 0, -4, 8, 1, 8);
		rig.rotate("right_wing", null, "70 - 60 * gliding + 5 * sin(time * 6)", null);
		rig.rotate("left_wing", null, "-70 + 60 * gliding - 5 * sin(time * 6)", null);
		rig.move("halo", null, "sin(time * 2)", null);
		DynamicPlayerPose pose = DynamicPlayerPose.builder()
				.rotate("right_arm", null, null, "20 * gliding").rotate("left_arm", null, null, "-20 * gliding")
				.build();
		return DynamicPlayerForm.when(DynamicPlayerTrigger.WORN)
				.withPose(pose)
				.withAddOns(rig.build(), GeneratedContentApi.addOnSkin(skin()))
				.withGlowingBones("halo")
				.withGlide(true);
	}

	static DynamicPlayerPose staffSpin() {
		return DynamicPlayerPose.builder()
				.rotate("right_arm", "-90", "0", "0").override("right_arm")
				.rotate("right_hand", null, null, "time * 720 * using")
				.move("right_hand", "-2 * using", null, null)
				.blend("min(1, form_time * 4)")
				.state("charged")
				.build();
	}

	@Test
	void formsRoundTripThroughTheCatalogFormat() throws Exception {
		DynamicPlayerForm wings = wings();
		DynamicPlayerForm decoded = DynamicPlayerFormJson.decode(DynamicPlayerFormJson.encode(wings));
		assertEquals(wings, decoded);

		DynamicPlayerForm staff = DynamicPlayerForm.when(DynamicPlayerTrigger.MAIN_HAND, DynamicPlayerTrigger.USING)
				.withPose(staffSpin()).withAttribute("minecraft:movement_speed",
						DynamicPlayerForm.Operation.ADD_MULTIPLIED_BASE, -0.2);
		DynamicContentDefinition definition = new DynamicContentDefinition(DynamicContentType.ITEM, "spin_staff",
				"Spin Staff", "Spins.", DynamicRarity.COMMON, 0L, "0".repeat(64), null, null, null, null,
				DynamicItemProperties.DEFAULT, null, DynamicBehaviorSource.completeLegacySource(null), null, List.of(),
				null, null, null, null, null, null, null, DynamicItemComponents.NONE, null, List.of(), staff);
		byte[] encoded = DynamicContentJson.encode(UUID.randomUUID(), 1, List.of(definition));
		DynamicContentJson.Decoded catalog = DynamicContentJson.decode(encoded);
		assertEquals(DynamicContentJson.CURRENT_FORMAT, catalog.format());
		assertEquals(staff, catalog.definitions().getFirst().playerForm());
	}

	@Test
	void poseLayersOnVanillaAnimation() {
		DynamicPlayerPose.Compiled compiled = staffSpin().compile();
		double[] sources = compiled.newSources();
		sources[DynamicRigSource.FORM_TIME.slot()] = 0.125; // half blended in
		float[] out = compiled.newOutput();
		compiled.evaluate(sources, out);
		assertEquals(0.5F, out[compiled.weightIndex()], 1e-6);

		// Overridden: halfway from vanilla's swing to the pose. Untouched parts stay vanilla.
		float[] arm = {0.6F, 0, 0.1F, -5, 2, 0, 1, 1, 1};
		compiled.layer(DynamicPlayerPose.Part.RIGHT_ARM, out, arm);
		assertEquals(0.6F + ((float) Math.toRadians(-90) - 0.6F) * 0.5F, arm[0], 1e-5);
		assertEquals(0.1F + (0 - 0.1F) * 0.5F, arm[2], 1e-5);
		assertEquals(-5, arm[3], 1e-6);
		float[] leg = {0.4F, 0, 0, -1.9F, 12, 0, 1, 1, 1};
		compiled.layer(DynamicPlayerPose.Part.RIGHT_LEG, out, leg);
		assertArrayEquals(new float[] {0.4F, 0, 0, -1.9F, 12, 0, 1, 1, 1}, leg);
		assertFalse(compiled.touches(DynamicPlayerPose.Part.HEAD));
		assertTrue(compiled.touches(DynamicPlayerPose.Part.RIGHT_HAND));

		// Additive channels add to vanilla's rotation, scaled by the blend.
		DynamicPlayerPose.Compiled tilt = DynamicPlayerPose.builder().rotate("head", "30", null, null).build().compile();
		float[] tiltOut = tilt.newOutput();
		tilt.evaluate(tilt.newSources(), tiltOut);
		float[] head = {0.2F, 0, 0, 0, 0, 0, 1, 1, 1};
		tilt.layer(DynamicPlayerPose.Part.HEAD, tiltOut, head);
		assertEquals(0.2F + (float) Math.toRadians(30), head[0], 1e-5);
		assertTrue(staffSpin().hasFirstPerson());
		assertTrue(staffSpin().hasThirdPerson());
	}

	@Test
	void invalidFormsExplainTheFix() throws Exception {
		assertThrows(IllegalArgumentException.class,
				() -> DynamicPlayerPose.builder().rotate("tail", "10", null, null).build());
		assertThrows(IllegalArgumentException.class,
				() -> DynamicPlayerPose.builder().rotate("head", "pull * 10", null, null).build());
		assertThrows(IllegalArgumentException.class,
				() -> DynamicPlayerPose.builder().rotate("head", "1", null, null).override("right_hand").build());

		DynamicRigBuilder loose = new DynamicRigBuilder();
		loose.bone("tail", null).texOffs(0, 0).addBox(0, 0, 0, 1, 1, 4);
		IllegalArgumentException anchor = assertThrows(IllegalArgumentException.class,
				() -> DynamicPlayerForm.when(DynamicPlayerTrigger.GRANTED)
						.withAddOns(loose.build(), GeneratedContentApi.addOnSkin(skin())));
		assertTrue(anchor.getMessage().contains("body"), anchor.getMessage());

		DynamicPlayerForm wornOnItem = DynamicPlayerForm.when(DynamicPlayerTrigger.WORN).withGlide(true);
		IllegalArgumentException trigger = assertThrows(IllegalArgumentException.class,
				() -> wornOnItem.validateFor(DynamicContentType.ITEM));
		assertTrue(trigger.getMessage().contains("held"), trigger.getMessage());
		assertThrows(IllegalArgumentException.class,
				() -> DynamicPlayerForm.when(DynamicPlayerTrigger.GRANTED).validateFor(DynamicContentType.ITEM));
		assertThrows(IllegalArgumentException.class, () -> DynamicPlayerShape.entity("minecraft:player"));
		assertThrows(IllegalArgumentException.class, () -> DynamicPlayerForm.when(DynamicPlayerTrigger.GRANTED)
				.withAttribute("minecraft:scale", DynamicPlayerForm.Operation.ADD_VALUE, 1));
		assertThrows(IllegalArgumentException.class,
				() -> DynamicPlayerForm.when(DynamicPlayerTrigger.GRANTED).withScale(20));
		assertThrows(IllegalArgumentException.class, () -> wings().withGlowingBones("tail"));
		DynamicPlayerForm.when(DynamicPlayerTrigger.GRANTED).withShape(DynamicPlayerShape.entity("minecraft:slime"))
				.validateFor(DynamicContentType.ITEM);
		assertEquals(Set.of(DynamicPlayerTrigger.WORN), wings().triggers());
	}

	@Test
	void transformationsRoundTripTheirShape() throws Exception {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("blob", null).pivot(0, 24, 0).texOffs(0, 0).addBox(-4, -8, -4, 8, 8, 8);
		rig.scale("blob", "1 + 0.1 * sin(walk * 4)", "1 - 0.1 * sin(walk * 4)", null);
		DynamicPlayerForm blob = DynamicPlayerForm.when(DynamicPlayerTrigger.GRANTED)
				.withShape(GeneratedContentApi.playerShape(rig.build(), skin(), 0.8F, 0.8F)).withScale(1.5F);
		assertEquals(blob, DynamicPlayerFormJson.decode(DynamicPlayerFormJson.encode(blob)));
		assertEquals(1, blob.textures().size());
		DynamicPlayerForm slime = DynamicPlayerForm.when(DynamicPlayerTrigger.GRANTED)
				.withShape(DynamicPlayerShape.entity("minecraft:slime").withSize(1.2F, 1.2F, 0));
		assertEquals(slime, DynamicPlayerFormJson.decode(DynamicPlayerFormJson.encode(slime)));
	}
}
