package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.transport.ConnectionGeometry;
import com.yeyito.littlechemistry.transport.DynamicBlockConnections;
import com.yeyito.littlechemistry.transport.DynamicConduitKind;
import com.yeyito.littlechemistry.transport.DynamicFluidTank;
import net.minecraft.core.Direction;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Preview sheets for connecting blocks (alone, a run, a junction) and tank contents. */
final class TransportPreview {
	private static final int CELL = 320;
	private static final PreviewRenderer.View VIEW = new PreviewRenderer.View("north+east above", 45, 30);

	private TransportPreview() {
	}

	static void write(GeneratedContentSpec content, Path directory, List<ContentPreview.Sheet> sheets) throws IOException {
		if (content.block() == null || content.blockModel() == null) return;
		DynamicBlockModel model = content.blockModel();
		DynamicBlockConnections connections = content.connections();
		if (connections != null) {
			List<PreviewImage> cells = new ArrayList<>();
			cells.add(cell("alone", scene(model, connections, List.of(new int[] {0, 0, 0}))));
			cells.add(cell("a run of three (west-east)", scene(model, connections, run(connections))));
			cells.add(cell("junction of every allowed side", scene(model, connections, junction(connections))));
			PreviewImage.grid(cells, 3).writePng(directory.resolve("connections.png"));
			sheets.add(new ContentPreview.Sheet("connections.png", "connected forms as neighbours of the same kind join: "
					+ "the block alone, three in a row, and a junction (the engine turns your north arm to each face)"));
		}
		DynamicFluidTank tank = content.transport() == null ? null : content.transport().tank();
		boolean belt = content.transport() != null && content.transport().conduit() != null
				&& content.transport().conduit().kind() == DynamicConduitKind.BELT;
		if (tank != null && tank.showContents() || belt) {
			PreviewMeshBuilder builder = base(model);
			for (DynamicBlockModelElement element : model.elements()) ContentPreviewMeshes.element(builder, model, element, id -> id);
			String label;
			if (belt) {
				builder.texture(new PreviewTexture("crate", 1, 1, new int[] {0xFFB5823C}));
				float top = 0;
				for (DynamicBlockModelElement element : model.elements()) if (element.collision()) top = Math.max(top, element.toY());
				box(builder, "crate", 6, top, 6, 10, top + 4, 10);
				label = "belt with an item riding on it (items move toward the model's north face)";
			} else {
				builder.texture(new PreviewTexture("contents", 1, 1, new int[] {0xC03F76E4}));
				float[] b = tank.contentsBox();
				box(builder, "contents", b[0], b[1], b[2], b[3], b[1] + (b[4] - b[1]) * 0.6F, b[5]);
				label = "tank 60% full (water shown; the real fluid's texture and tint render in game)";
			}
			PreviewRenderer.sheet(builder.build(), List.of(VIEW, new PreviewRenderer.View("north", 0, 0)), CELL, 2)
					.writePng(directory.resolve("transport.png"));
			sheets.add(new ContentPreview.Sheet("transport.png", label));
		}
	}

	private static PreviewImage cell(String label, PreviewMesh mesh) {
		return PreviewRenderer.sheet(mesh, List.of(new PreviewRenderer.View(label, 45, 30)), CELL, 1);
	}

	private static List<int[]> run(DynamicBlockConnections connections) {
		if (connections.sides() == com.yeyito.littlechemistry.transport.DynamicConnectionSides.VERTICAL) {
			return List.of(new int[] {0, -1, 0}, new int[] {0, 0, 0}, new int[] {0, 1, 0});
		}
		return List.of(new int[] {-1, 0, 0}, new int[] {0, 0, 0}, new int[] {1, 0, 0});
	}

	private static List<int[]> junction(DynamicBlockConnections connections) {
		List<int[]> cells = new ArrayList<>();
		cells.add(new int[] {0, 0, 0});
		for (Direction direction : Direction.values()) {
			if (connections.sides().allows(direction)) {
				cells.add(new int[] {direction.getStepX(), direction.getStepY(), direction.getStepZ()});
			}
		}
		return cells;
	}

	/** Blocks at the given cells, each joined to every neighbour cell present. */
	private static PreviewMesh scene(DynamicBlockModel model, DynamicBlockConnections connections, List<int[]> cells) {
		PreviewMeshBuilder builder = base(model);
		for (int[] cell : cells) {
			int mask = 0;
			for (Direction direction : Direction.values()) {
				if (!connections.sides().allows(direction)) continue;
				for (int[] other : cells) {
					if (other[0] == cell[0] + direction.getStepX() && other[1] == cell[1] + direction.getStepY()
							&& other[2] == cell[2] + direction.getStepZ()) mask |= ConnectionGeometry.bit(direction);
				}
			}
			builder.push().translate(cell[0] * 16, cell[1] * 16, cell[2] * 16);
			for (DynamicBlockModelElement element : ConnectionGeometry.elements(model.elements(), connections, mask)) {
				ContentPreviewMeshes.element(builder, model, element, id -> id);
			}
			builder.pop();
		}
		return builder.build();
	}

	private static PreviewMeshBuilder base(DynamicBlockModel model) {
		PreviewMeshBuilder builder = new PreviewMeshBuilder();
		for (DynamicBlockTexture texture : model.textures()) {
			builder.texture(ContentPreviewMeshes.texture(texture.id(), texture.texture()));
		}
		return builder;
	}

	private static void box(PreviewMeshBuilder builder, String texture, float x0, float y0, float z0, float x1, float y1,
			float z1) {
		float[] uv = {0, 1, 1, 1, 1, 0, 0, 0};
		builder.quad(new float[] {x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0}, uv, texture, true);
		builder.quad(new float[] {x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1}, uv, texture, true);
		builder.quad(new float[] {x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1}, uv, texture, true);
		builder.quad(new float[] {x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0}, uv, texture, true);
		builder.quad(new float[] {x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1}, uv, texture, true);
		builder.quad(new float[] {x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0}, uv, texture, true);
	}
}
