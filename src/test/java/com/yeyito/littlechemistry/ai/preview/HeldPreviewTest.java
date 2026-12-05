package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.ai.generation.GeneratedContentApi;
import com.yeyito.littlechemistry.content.DynamicHeldModel;
import com.yeyito.littlechemistry.content.DynamicHeldType;
import com.yeyito.littlechemistry.content.DynamicRigBuilder;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

final class HeldPreviewTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	/** A 1x16 stick along the icon's diagonal like a sword icon, and a red marker at its top. */
	static DynamicHeldModel stick() throws Exception {
		DynamicRigBuilder rig = new DynamicRigBuilder();
		rig.bone("stick", null).pivot(8, 8, 8).rotation(0, 0, 45).texOffs(0, 0).addBox(-0.5F, -8, -0.5F, 1, 16, 1);
		rig.bone("tip", "stick").pivot(0, -8, 0).texOffs(8, 0).addBox(-1, -2, -1, 2, 2, 2);
		rig.rotate("tip", null, "using * 90", null);
		int[] pixels = new int[16 * 32];
		for (int index = 0; index < pixels.length; index++) {
			pixels[index] = (index % 16) >= 8 ? 0xFFD02020 : 0xFF8A5A2A;
		}
		return GeneratedContentApi.heldModel(rig.build(), DynamicTextureSpec.fromArgb(16, 32, pixels));
	}

	@Test
	void firstPersonToolSitsLowRightInFrontOfTheCamera() throws Exception {
		PreviewMesh mesh = HeldPreview.firstPerson(stick(), DynamicHeldType.TOOL, false);
		float[] center = center(mesh);
		assertTrue(center[0] > 0, "right of the view centre");
		assertTrue(center[1] < 0, "below the view centre");
		assertTrue(center[2] < 0, "in front of the camera");
	}

	@Test
	void thirdPersonItemIsAtTheRightHandBelowTheShoulder() throws Exception {
		PreviewMesh mesh = HeldPreview.thirdPerson(stick(), DynamicHeldType.TOOL, false);
		float[] bounds = new float[] {Float.MAX_VALUE, -Float.MAX_VALUE};
		for (PreviewQuad quad : mesh.quads()) {
			if (!quad.texture().equals(HeldPreview.SKIN)) continue;
			for (int corner = 0; corner < 4; corner++) {
				bounds[0] = Math.min(bounds[0], quad.xyz()[corner * 3 + 1]);
				bounds[1] = Math.max(bounds[1], quad.xyz()[corner * 3 + 1]);
			}
		}
		// The shoulder pivots 22 pixels above the feet and the grip sits ten pixels down the raised arm.
		assertTrue(bounds[0] < 14 && bounds[1] > 13, java.util.Arrays.toString(bounds));
	}

	@Test
	void sheetsRender() throws Exception {
		PreviewImage rest = HeldPreview.sheet(stick(), DynamicHeldType.TOOL, icon(), false, 160);
		PreviewImage using = HeldPreview.sheet(stick().withGuiModel(true), DynamicHeldType.ROD, icon(), true, 160);
		assertTrue(rest.width() > 0 && using.height() > 0);
		String directory = System.getenv("LC_HELD_FIXTURE_DIR");
		if (directory != null && !directory.isBlank()) {
			rest.writePng(Path.of(directory, "stick-held.png"));
			using.writePng(Path.of(directory, "stick-held-using.png"));
			HeldPreview.sheet(com.yeyito.littlechemistry.content.DynamicHeldModelFixtures.drill(), DynamicHeldType.TOOL,
					icon(), false, 320).writePng(Path.of(directory, "drill-held.png"));
			HeldPreview.sheet(com.yeyito.littlechemistry.content.DynamicHeldModelFixtures.drill(), DynamicHeldType.TOOL,
					icon(), true, 320).writePng(Path.of(directory, "drill-held-using.png"));
		}
	}

	/** Renders every held model in a world catalog ({@code LC_HELD_CATALOG}) into {@code LC_HELD_FIXTURE_DIR}. */
	@Test
	void catalogSheets() throws Exception {
		String catalog = System.getenv("LC_HELD_CATALOG");
		String directory = System.getenv("LC_HELD_FIXTURE_DIR");
		if (catalog == null || catalog.isBlank() || directory == null || directory.isBlank()) return;
		var decoded = com.yeyito.littlechemistry.content.DynamicContentJson.decode(
				java.nio.file.Files.readAllBytes(Path.of(catalog)));
		for (var definition : decoded.definitions()) {
			DynamicHeldModel model = definition.itemVisuals().heldModel();
			if (model == null) continue;
			String name = definition.name();
			DynamicHeldType type = definition.item().heldType();
			HeldPreview.sheet(model, type, definition.texture(), false, 320).writePng(Path.of(directory, name + "-held.png"));
			HeldPreview.sheet(model, type, definition.texture(), true, 320)
					.writePng(Path.of(directory, name + "-held-using.png"));
		}
	}

	private static DynamicTextureSpec icon() {
		int[] pixels = new int[256];
		for (int index = 0; index < 16; index++) pixels[(15 - index) * 16 + index] = 0xFF8A5A2A;
		return DynamicTextureSpec.fromArgb(16, 16, pixels);
	}

	private static float[] center(PreviewMesh mesh) {
		float[] sum = new float[3];
		int count = 0;
		for (PreviewQuad quad : mesh.quads()) for (int corner = 0; corner < 4; corner++) {
			for (int axis = 0; axis < 3; axis++) sum[axis] += quad.xyz()[corner * 3 + axis];
			count++;
		}
		return new float[] {sum[0] / count, sum[1] / count, sum[2] / count};
	}
}
