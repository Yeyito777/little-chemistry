package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockRigFixtures;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class BlockRigPreviewTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void restAndMovingMeshesIncludeTheRigWhereTheGameDrawsIt() throws Exception {
		DynamicBlockModel model = DynamicBlockRigFixtures.wheelModel();
		PreviewMesh rest = ContentPreviewMeshes.block(DynamicBlockShape.CUSTOM, model, null, null);
		float[] bounds = bounds(rest, "rig");
		// Lid: rig x -7..7 is element 1..15 at y 15..16; the wheel's 14-pixel disc spans element y 1..15.
		assertEquals(1, bounds[0], 0.1, "lid reaches element x 1");
		assertEquals(15, bounds[3], 0.1, "lid reaches element x 15");
		assertEquals(1, bounds[1], 0.1);
		assertEquals(16, bounds[4], 0.1);
		PreviewMesh moving = ContentPreviewMeshes.block(DynamicBlockShape.CUSTOM, model, null, null,
				ContentPreviewMeshes.blockMovingSources(model.rig(), 0.6));
		float[] open = bounds(moving, "rig");
		assertTrue(open[4] > 16 + 10, "the lid swings up above the cell when open: " + open[4]);
		PreviewMesh item = ContentPreviewMeshes.blockItem(DynamicBlockShape.CUSTOM, model, null);
		float[] itemBounds = bounds(item, null);
		for (int axis = 0; axis < 3; axis++) {
			assertTrue(itemBounds[axis] >= -0.01F && itemBounds[axis + 3] <= 16.01F, java.util.Arrays.toString(itemBounds));
		}
		String directory = System.getenv("LC_BLOCKRIG_FIXTURE_DIR");
		if (directory != null && !directory.isBlank()) {
			PreviewRenderer.sheet(rest, PreviewRenderer.BLOCK_VIEWS, 320, 2).writePng(Path.of(directory, "wheel-block.png"));
			PreviewRenderer.sheet(moving, PreviewRenderer.BLOCK_VIEWS, 320, 2)
					.writePng(Path.of(directory, "wheel-block-moving.png"));
			PreviewRenderer.sheet(item, List.of(PreviewRenderer.BLOCK_GUI_VIEW), 320, 1)
					.writePng(Path.of(directory, "wheel-item.png"));
		}
	}

	private static float[] bounds(PreviewMesh mesh, String texture) {
		float[] bounds = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE,
				-Float.MAX_VALUE};
		for (PreviewQuad quad : mesh.quads()) {
			if (texture != null && !quad.texture().equals(texture)) continue;
			for (int corner = 0; corner < 4; corner++) {
				for (int axis = 0; axis < 3; axis++) {
					bounds[axis] = Math.min(bounds[axis], quad.xyz()[corner * 3 + axis]);
					bounds[axis + 3] = Math.max(bounds[axis + 3], quad.xyz()[corner * 3 + axis]);
				}
			}
		}
		return bounds;
	}
}
