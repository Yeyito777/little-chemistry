package com.yeyito.littlechemistry.ai.preview;

import com.mojang.math.OctahedralGroup;
import com.yeyito.littlechemistry.content.DynamicBlockAttach;
import com.yeyito.littlechemistry.content.DynamicBlockModelBounds;
import com.yeyito.littlechemistry.content.DynamicBlockOrientation;
import com.yeyito.littlechemistry.content.DynamicBlockPlacement;
import com.yeyito.littlechemistry.content.DynamicBlockRotation;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.properties.AttachFace;
import org.joml.Matrix3fc;
import org.joml.Vector3f;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Preview sheets for block world rules: models reaching past their cell (drawn on a floor grid with the block's own
 * cell marked) and placement rules (the block on each face it attaches to, turned as placement turns it).
 */
public final class BlockRulesPreview {
	private static final int CELL = 320;
	private static final String STONE = "lc_preview_support";
	private static final String GRID = "lc_preview_grid";
	private static final String HOME = "lc_preview_home";
	private static final String POST = "lc_preview_post";

	private BlockRulesPreview() {
	}

	/** Writes the sheets that apply to {@code content} and describes them. */
	static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		if (content.block() == null || content.blockModel() == null) return sheets;
		PreviewMesh block = model(content);
		if (overhangs(content)) {
			PreviewRenderer.sheet(withCell(block), PreviewRenderer.BLOCK_VIEWS.subList(0, 3), CELL, 3)
					.writePng(directory.resolve("block-overhang.png"));
			sheets.add(new ContentPreview.Sheet("block-overhang.png", "the model on a 3x3 floor of cells with its own "
					+ "cell marked orange and that cell's corners as dark posts: everything outside reaches into "
					+ "neighbouring blocks"));
		}
		DynamicBlockPlacement placement = content.block().placement();
		if (placement != null) {
			placement(content, placement, block).writePng(directory.resolve("block-placement.png"));
			sheets.add(new ContentPreview.Sheet("block-placement.png", "the block placed on each face it attaches to, "
					+ "turned the way placement turns it (" + placement.rotation().serializedName() + "), against a "
					+ "grey support block; the player stands to the south-east"));
		}
		return sheets;
	}

	private static PreviewMesh model(GeneratedContentSpec content) {
		var assembly = content.block().assembly() == null ? null : content.block().assembly().initialVariant();
		return ContentPreviewMeshes.block(content.block().shape(), content.blockModel(), assembly, null);
	}

	private static boolean overhangs(GeneratedContentSpec content) {
		var block = content.block();
		if (block.assembly() != null) {
			for (var variant : block.assembly().variants()) {
				for (var cell : variant.cells()) if (DynamicBlockModelBounds.overhangs(cell.elements())) return true;
			}
			return false;
		}
		return block.shape() == com.yeyito.littlechemistry.content.DynamicBlockShape.CUSTOM
				&& DynamicBlockModelBounds.overhangs(content.blockModel().elements());
	}

	private static PreviewImage placement(GeneratedContentSpec content, DynamicBlockPlacement placement,
			PreviewMesh block) {
		Map<String, PreviewMesh> views = new LinkedHashMap<>();
		DynamicBlockRotation rotation = content.block().rotation();
		if (placement.rotation() == DynamicBlockRotation.AXIS) {
			views.put("axis y (clicked top/bottom)", oriented(block, rotation, AttachFace.FLOOR, Direction.NORTH, null));
			views.put("axis x (clicked east/west)", oriented(block, rotation, AttachFace.WALL, Direction.EAST, null));
			views.put("axis z (clicked north/south)", oriented(block, rotation, AttachFace.WALL, Direction.SOUTH, null));
		} else {
			// The player stands south-east of the block, so a block facing the player faces south.
			Direction toward = content.block().facesPlayer() ? Direction.SOUTH : Direction.NORTH;
			for (DynamicBlockAttach face : placement.attach()) {
				Direction facing = face == DynamicBlockAttach.WALL ? Direction.SOUTH : toward;
				Direction support = DynamicBlockPlacement.supportSide(face, facing);
				views.put(face.serializedName() + (face == DynamicBlockAttach.WALL ? " (wall to the north)" : ""),
						oriented(block, rotation, face.face(), facing, support));
			}
		}
		List<PreviewImage> cells = new ArrayList<>();
		for (var entry : views.entrySet()) {
			cells.add(PreviewRenderer.sheet(entry.getValue(),
					List.of(new PreviewRenderer.View(entry.getKey(), 135, 25)), CELL, 1));
		}
		return PreviewImage.grid(cells, Math.min(3, cells.size()));
	}

	/** The block turned as placed, with a support block on {@code support} (null: none). */
	static PreviewMesh oriented(PreviewMesh block, DynamicBlockRotation rotation, AttachFace face, Direction facing,
			Direction support) {
		OctahedralGroup orientation = DynamicBlockOrientation.of(rotation, face, facing);
		Matrix3fc matrix = orientation.transformation();
		List<PreviewQuad> quads = new ArrayList<>();
		Vector3f scratch = new Vector3f();
		for (PreviewQuad quad : block.quads()) {
			float[] xyz = new float[12];
			for (int corner = 0; corner < 4; corner++) {
				scratch.set(quad.xyz()[corner * 3] - 8, quad.xyz()[corner * 3 + 1] - 8, quad.xyz()[corner * 3 + 2] - 8);
				matrix.transform(scratch);
				xyz[corner * 3] = scratch.x + 8;
				xyz[corner * 3 + 1] = scratch.y + 8;
				xyz[corner * 3 + 2] = scratch.z + 8;
			}
			quads.add(new PreviewQuad(xyz, quad.uv(), quad.texture(), quad.shade()));
		}
		Map<String, PreviewTexture> textures = new LinkedHashMap<>(block.textures());
		if (support != null) {
			textures.put(STONE, solid(STONE, 0xFF8A8A86, 0xFF7A7A76));
			cube(quads, STONE, support.getStepX() * 16, support.getStepY() * 16, support.getStepZ() * 16, 16, 16, 16);
		}
		return new PreviewMesh(quads, textures);
	}

	/** The block over a 3x3 floor of cells, its own cell orange with dark corner posts. */
	static PreviewMesh withCell(PreviewMesh block) {
		List<PreviewQuad> quads = new ArrayList<>(block.quads());
		Map<String, PreviewTexture> textures = new LinkedHashMap<>(block.textures());
		textures.put(GRID, solid(GRID, 0xFFB8B8B0, 0xFFA4A49C));
		textures.put(HOME, solid(HOME, 0xFFE08A2E, 0xFFD07A20));
		textures.put(POST, solid(POST, 0xFF202020, 0xFF202020));
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				float y = -0.05F;
				float x0 = x * 16, z0 = z * 16;
				quads.add(new PreviewQuad(new float[] {x0, y, z0 + 16, x0 + 16, y, z0 + 16, x0 + 16, y, z0, x0, y, z0},
						new float[] {0, 16, 16, 16, 16, 0, 0, 0}, x == 0 && z == 0 ? HOME : GRID, true));
			}
		}
		for (float[] corner : new float[][] {{0, 0}, {16, 0}, {0, 16}, {16, 16}}) {
			cube(quads, POST, corner[0] - 0.2F, 0, corner[1] - 0.2F, 0.4F, 16, 0.4F);
		}
		return new PreviewMesh(quads, textures);
	}

	private static void cube(List<PreviewQuad> quads, String texture, float x, float y, float z, float w, float h, float d) {
		float x1 = x + w, y1 = y + h, z1 = z + d;
		float[] uv = {0, 16, 16, 16, 16, 0, 0, 0};
		quads.add(new PreviewQuad(new float[] {x, y, z1, x1, y, z1, x1, y1, z1, x, y1, z1}, uv, texture, true));
		quads.add(new PreviewQuad(new float[] {x1, y, z, x, y, z, x, y1, z, x1, y1, z}, uv, texture, true));
		quads.add(new PreviewQuad(new float[] {x1, y, z1, x1, y, z, x1, y1, z, x1, y1, z1}, uv, texture, true));
		quads.add(new PreviewQuad(new float[] {x, y, z, x, y, z1, x, y1, z1, x, y1, z}, uv, texture, true));
		quads.add(new PreviewQuad(new float[] {x, y1, z1, x1, y1, z1, x1, y1, z, x, y1, z}, uv, texture, true));
		quads.add(new PreviewQuad(new float[] {x, y, z, x1, y, z, x1, y, z1, x, y, z1}, uv, texture, true));
	}

	private static PreviewTexture solid(String id, int light, int dark) {
		int[] pixels = new int[16 * 16];
		for (int index = 0; index < pixels.length; index++) {
			int x = index % 16, y = index / 16;
			pixels[index] = x == 0 || y == 0 || x == 15 || y == 15 ? dark : light;
		}
		return new PreviewTexture(id, 16, 16, pixels);
	}
}
