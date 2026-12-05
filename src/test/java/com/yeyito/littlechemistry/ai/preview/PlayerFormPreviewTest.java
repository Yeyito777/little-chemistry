package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicPlayerForm;
import com.yeyito.littlechemistry.content.DynamicPlayerFormFixtures;
import com.yeyito.littlechemistry.content.DynamicPlayerPose;
import com.yeyito.littlechemistry.content.DynamicPlayerShape;
import com.yeyito.littlechemistry.content.DynamicPlayerTrigger;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class PlayerFormPreviewTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void raisedArmPointsForwardAndUp() {
		DynamicPlayerForm form = DynamicPlayerForm.when(DynamicPlayerTrigger.HELD).withPose(DynamicPlayerPose.builder()
				.rotate("right_arm", "-150", null, null).override("right_arm").build());
		float[][] parts = PlayerFormPreview.parts(form, true, false);
		assertEquals(Math.toRadians(-150), parts[2][0], 1e-5, "override replaces the walking swing");
		assertNotEquals(0, parts[3][0], "the other arm keeps vanilla's swing");
	}

	@Test
	void wingsFollowTheBodyAndSpreadWhenMoving() throws Exception {
		DynamicPlayerForm wings = DynamicPlayerFormFixtures.wings();
		float restSpan = span(PlayerFormPreview.body(wings, false));
		float movingSpan = span(PlayerFormPreview.body(wings, true));
		assertTrue(movingSpan > restSpan, restSpan + " -> " + movingSpan);
		float backZ = -Float.MAX_VALUE;
		for (PreviewQuad quad : PlayerFormPreview.body(wings, false).quads()) {
			if (!quad.texture().equals(PlayerFormPreview.ADDONS)) continue;
			for (int corner = 0; corner < 4; corner++) backZ = Math.max(backZ, quad.xyz()[corner * 3 + 2]);
		}
		assertTrue(backZ > 2, "wings sit behind the torso: " + backZ);
	}

	@Test
	void sheetsRender(@TempDir Path directory) throws Exception {
		DynamicPlayerForm form = DynamicPlayerFormFixtures.wings()
				.withPose(DynamicPlayerFormFixtures.staffSpin())
				.withShape(DynamicPlayerShape.entity("minecraft:slime"));
		List<ContentPreview.Sheet> sheets = PlayerFormPreview.write(form, directory, 160);
		assertEquals(List.of("player.png", "player-moving.png", "player-first-person.png", "player-shape.png"),
				sheets.stream().map(ContentPreview.Sheet::file).toList());
		for (ContentPreview.Sheet sheet : sheets) assertTrue(Files.size(directory.resolve(sheet.file())) > 500);
		String keep = System.getenv("LC_PLAYER_PREVIEW_DIR");
		if (keep != null && !keep.isBlank()) {
			Files.createDirectories(Path.of(keep));
			PlayerFormPreview.write(form, Path.of(keep), 320);
		}
	}

	/** Width across x of the add-on quads (wing tips), in pixels. */
	private static float span(PreviewMesh mesh) {
		float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
		for (PreviewQuad quad : mesh.quads()) {
			if (!quad.texture().equals(PlayerFormPreview.ADDONS)) continue;
			for (int corner = 0; corner < 4; corner++) {
				min = Math.min(min, quad.xyz()[corner * 3]);
				max = Math.max(max, quad.xyz()[corner * 3]);
			}
		}
		return max - min;
	}
}
