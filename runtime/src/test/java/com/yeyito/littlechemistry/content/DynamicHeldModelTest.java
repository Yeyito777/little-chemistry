package com.yeyito.littlechemistry.content;

import com.google.gson.GsonBuilder;
import com.yeyito.littlechemistry.ai.generation.GeneratedContentApi;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemDisplayContext;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class DynamicHeldModelTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	/** A pickaxe-like drill along the icon's diagonal: grip bottom-left, spinning bit top-right, glowing core. */
	static DynamicHeldModel drill() throws Exception {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		// Local -Y ("up") turned 45 degrees toward the icon's top-right.
		rig.bone("drill", null).pivot(7, 9, 8).rotation(0, 0, 45)
				.texOffs(0, 0).addBox(-1, 0, -1, 2, 6, 2)
				.texOffs(8, 0).addBox(-2, -4, -2, 4, 4, 4);
		rig.bone("core", "drill").pivot(0, -2, -2).texOffs(0, 8).addBox(-1, -1, -0.5F, 2, 2, 1);
		rig.bone("bit", "drill").pivot(0, -4, 0)
				.texOffs(0, 16).addBox(-1.5F, -2, -1.5F, 3, 2, 3)
				.texOffs(12, 16).addBox(-1, -5, -1, 2, 3, 2)
				.texOffs(20, 16).addBox(-0.5F, -7, -0.5F, 1, 2, 1);
		rig.rotate("bit", null, "time * 360 * (0.25 + 2 * using + 2 * state.spinning)", null).state("spinning");
		rig.scale("core", "1 + 0.15 * sin(time * 720) * using", "1 + 0.15 * sin(time * 720) * using", null);
		DynamicHeldModel model = GeneratedContentApi.heldModel(rig.build(), skin());
		return model.withGlowingBones("core");
	}

	static DynamicTextureSpec skin() {
		int[] pixels = new int[32 * 32];
		for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
			int color;
			if (y < 8 && x < 8) color = (x + y) % 3 == 0 ? 0xFF4A2E1A : 0xFF5C3A22; // grip
			else if (y < 8 && x < 24) color = y == 0 || y == 7 ? 0xFF3A3F46 : 0xFF7C8590; // body
			else if (y >= 8 && y < 11 && x < 6) color = 0xFF5CF2FF; // core
			else if (y >= 16 && y < 21 && x < 28) color = (x + y) % 2 == 0 ? 0xFFE0B040 : 0xFFB0802A; // bit
			else color = 0;
			pixels[y * 32 + x] = color;
		}
		return DynamicTextureSpec.fromArgb(32, 32, pixels);
	}

	@Test
	void drillValidatesRoundTripsAndKeepsItsDisplay() throws Exception {
		DynamicHeldModel model = drill().withDisplay(DynamicHeldView.GROUND,
				GeneratedContentApi.display(0, 0, 0, 0, 2, 0, 0.6F));
		DynamicHeldModel decoded = DynamicContentJson.decodeHeldModel(DynamicContentJson.encodeHeldModel(model));
		assertEquals(model.rig(), decoded.rig());
		assertEquals(model.skin(), decoded.skin());
		assertEquals(model.display(), decoded.display());
		assertEquals(List.of("core"), decoded.glowingBones());
		assertEquals(List.of("spinning"), decoded.rig().states());
		writeFixture(model);
	}

	@Test
	void displayDefaultsFollowTheHeldTypeAndOverridesCoverBothHands() throws Exception {
		DynamicHeldModel model = drill();
		DynamicHeldModel.Display tool = DynamicHeldDisplay.resolve(DynamicHeldType.TOOL, model,
				ItemDisplayContext.THIRD_PERSON_RIGHT_HAND);
		assertEquals(-90, tool.rotationY());
		assertEquals(55, tool.rotationZ());
		assertEquals(90, DynamicHeldDisplay.resolve(DynamicHeldType.TOOL, model,
				ItemDisplayContext.THIRD_PERSON_LEFT_HAND).rotationY());
		assertNull(DynamicHeldDisplay.resolve(DynamicHeldType.TOOL, model, ItemDisplayContext.GUI));
		assertEquals(DynamicHeldDisplay.GUI_3D, DynamicHeldDisplay.resolve(DynamicHeldType.TOOL,
				model.withGuiModel(true), ItemDisplayContext.GUI));
		DynamicHeldModel.Display custom = GeneratedContentApi.display(10, 20, 30, 1, 2, 3, 1.2F);
		DynamicHeldModel overridden = model.withDisplay(DynamicHeldView.FIRST_PERSON, custom);
		assertEquals(custom, DynamicHeldDisplay.resolve(DynamicHeldType.TOOL, overridden,
				ItemDisplayContext.FIRST_PERSON_RIGHT_HAND));
		assertEquals(custom, DynamicHeldDisplay.resolve(DynamicHeldType.TOOL, overridden,
				ItemDisplayContext.FIRST_PERSON_LEFT_HAND));
		assertEquals(0.5F, DynamicHeldDisplay.resolve(DynamicHeldType.REGULAR, model, ItemDisplayContext.GROUND).scaleX());
	}

	@Test
	void limitsAreEnforcedWithActionableMessages() throws Exception {
		DynamicRigBuilder tooFar = new DynamicRigBuilder();
		tooFar.bone("pole", null).pivot(8, 8, 8).texOffs(0, 0).addBox(-1, -60, -1, 2, 2, 2);
		IllegalArgumentException far = assertThrows(IllegalArgumentException.class,
				() -> GeneratedContentApi.heldModel(tooFar.build(), skin()));
		assertTrue(far.getMessage().contains("keep it within -24..40"), far.getMessage());

		DynamicRigBuilder many = new DynamicRigBuilder();
		DynamicRigBuilder.Bone bone = many.bone("b", null);
		for (int index = 0; index <= DynamicHeldModel.MAX_CUBES; index++) bone.texOffs(0, 0).addBox(0, 0, 0, 1, 1, 1);
		assertThrows(IllegalArgumentException.class, () -> GeneratedContentApi.heldModel(many.build(), skin()));

		DynamicRigBuilder sources = new DynamicRigBuilder();
		sources.bone("b", null).texOffs(0, 0).addBox(0, 0, 0, 1, 1, 1);
		sources.rotate("b", "walk * 10", null, null);
		IllegalArgumentException walk = assertThrows(IllegalArgumentException.class,
				() -> GeneratedContentApi.heldModel(sources.build(), skin()));
		assertTrue(walk.getMessage().contains("pull"), walk.getMessage());

		assertThrows(IllegalArgumentException.class, () -> drill().withGlowingBones("missing"));
		assertThrows(IllegalArgumentException.class, () -> GeneratedContentApi.display(0, 0, 0, 90, 0, 0, 1));
		assertThrows(IllegalArgumentException.class, () -> GeneratedContentApi.display(0, 0, 0, 0, 0, 0, 0));
		DynamicRigBuilder anchored = new DynamicRigBuilder();
		anchored.bone("b", "body").texOffs(0, 0).addBox(0, 0, 0, 1, 1, 1);
		assertThrows(IllegalArgumentException.class, () -> GeneratedContentApi.heldModel(anchored.build(), skin()));
	}

	@Test
	void heldModelsBelongToItemsOnly() throws Exception {
		DynamicItemVisuals visuals = DynamicItemVisuals.held(drill());
		assertFalse(visuals.isEmpty());
		assertTrue(visuals.textureHashes().isEmpty(), "the skin is not an extruded icon state");
		assertNotNull(visuals.heldSkinHash());
		DynamicHeldState state = new DynamicHeldState(Map.of("spinning", 1F, "bad", Float.NaN));
		assertEquals(Map.of("spinning", 1F), state.values());
	}

	/** With LC_HELD_FIXTURE_DIR set, writes the drill's canonical JSON for hand-injecting into a test world. */
	private static void writeFixture(DynamicHeldModel model) throws Exception {
		String directory = System.getenv("LC_HELD_FIXTURE_DIR");
		if (directory == null || directory.isBlank()) return;
		Path path = Path.of(directory).resolve("drill-held-model.json");
		Files.createDirectories(path.getParent());
		Files.writeString(path, new GsonBuilder().setPrettyPrinting().create()
				.toJson(DynamicContentJson.encodeHeldModel(model)));
	}
}
