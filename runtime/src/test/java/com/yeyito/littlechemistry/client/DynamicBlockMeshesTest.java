package com.yeyito.littlechemistry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.yeyito.littlechemistry.content.DynamicBlockElementRotation;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.SharedConstants;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.util.LightCoordsUtil;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class DynamicBlockMeshesTest {
	private static final int[] LIGHT = {
			LightCoordsUtil.pack(1, 15), LightCoordsUtil.pack(9, 3), LightCoordsUtil.pack(4, 7),
			LightCoordsUtil.pack(12, 0), LightCoordsUtil.pack(0, 11), LightCoordsUtil.pack(6, 6)};

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void replayMatchesTheDirectRendererForEveryShape() {
		DynamicBlockModel custom = model(List.of(
				element(0, 0, 0, 16, 2, 16, "base", "top"),
				element(2, 2, 2, 14, 12, 4, "top", "side"),
				element(7, 2, 7, 9, 15, 9, "side", "side").rotated(new DynamicBlockElementRotation(8, 8, 8, 0, 30, 12, false)),
				element(1, 12, 1, 15, 13, 15, "glass", "glass")));
		assertSame(DynamicBlockShape.CUSTOM, custom, null, false, false, false, false);
		DynamicBlockModel preset = model(List.of());
		for (DynamicBlockShape shape : List.of(DynamicBlockShape.FULL_CUBE, DynamicBlockShape.SLAB, DynamicBlockShape.CROSS,
				DynamicBlockShape.STAR, DynamicBlockShape.TORCH)) {
			assertSame(shape, preset, null, false, false, false, false);
		}
		assertSame(DynamicBlockShape.FENCE, preset, null, true, false, true, true);
		assertSame(DynamicBlockShape.CUSTOM, custom, List.of(element(0, 0, 0, 8, 16, 8, "top", "base")),
				false, false, false, false);
	}

	@Test
	void replayMatchesTheDirectRendererForTheLiveCatalog() throws Exception {
		Path catalog = Path.of(System.getProperty("user.home"),
				"Workspace/servers/little-chemistry/world/little-chemistry/dynamic-content.json");
		// Opt-in: the live catalog changes as players invent (e.g. tag-based rules unit tests cannot resolve).
		if (!"1".equals(System.getenv("LC_LIVE_CATALOG_TESTS")) || !Files.isReadable(catalog)) return;
		for (DynamicContentDefinition definition : DynamicContentJson.decode(Files.readAllBytes(catalog)).definitions()) {
			if (definition.block() == null || definition.blockModel() == null) continue;
			var assembly = definition.block().assembly();
			List<DynamicBlockModelElement> cell = assembly == null ? null
					: assembly.variants().getFirst().cells().getFirst().elements();
			assertSame(definition.block().shape(), definition.blockModel(), cell, false, false, false, false);
		}
	}

	@Test
	void solidNeighboursHideOnlyTheQuadsOnThatSide() {
		DynamicBlockModel model = model(List.of(element(0, 0, 0, 16, 16, 16, "base", "base"),
				element(4, 0, 0, 12, 8, 16, "top", "top")));
		DynamicBlockMeshes.Mesh mesh = DynamicBlockMeshes.mesh(DynamicBlockShape.CUSTOM, model, null,
				false, false, false, false);
		List<float[]> all = replay(mesh, null, new PoseStack(), 0);
		List<float[]> north = replay(mesh, null, new PoseStack(), 1 << Direction.NORTH.ordinal());
		// The full cube's north quad and the inner element's north quad (flush with z=0) both go; nothing else.
		assertEquals(all.size() - 8, north.size());
		for (float[] vertex : north) assertTrue(vertex[2] > 1.0E-4F || vertex[8] != -1.0F);
		// Everything hidden: only the inner element's west, east, and top faces are off the block's surface.
		assertEquals(12, replay(mesh, null, new PoseStack(), 0x3F).size());
	}

	private static void assertSame(DynamicBlockShape shape, DynamicBlockModel model, List<DynamicBlockModelElement> cell,
			boolean north, boolean east, boolean south, boolean west) {
		DynamicBlockMeshes.Mesh mesh = DynamicBlockMeshes.mesh(shape, model, cell, north, east, south, west);
		PoseStack pose = new PoseStack();
		pose.translate(3, -2, 7);
		pose.rotateAround(Axis.YP.rotationDegrees(90), 0.5F, 0.5F, 0.5F);
		for (String texture : mesh.textureIds()) {
			Capture direct = new Capture();
			if (cell != null) {
				DynamicBlockModelRenderer.renderElements(model, cell, texture, pose.last(), direct, LIGHT,
						OverlayTexture.NO_OVERLAY);
			} else {
				DynamicBlockModelRenderer.render(shape, model, texture, pose.last(), direct, LIGHT,
						OverlayTexture.NO_OVERLAY, north, east, south, west);
			}
			List<float[]> replayed = replay(mesh, texture, pose, 0);
			assertEquals(direct.vertices.size(), replayed.size(), shape + " " + texture);
			for (int index = 0; index < replayed.size(); index++) {
				float[] expected = direct.vertices.get(index);
				float[] actual = replayed.get(index);
				for (int component = 0; component < expected.length; component++) {
					assertEquals(expected[component], actual[component], 1.0E-4F,
							shape + " " + texture + " vertex " + index + " component " + component);
				}
			}
		}
	}

	private static List<float[]> replay(DynamicBlockMeshes.Mesh mesh, String texture, PoseStack pose, int hidden) {
		Capture capture = new Capture();
		DynamicBlockMeshes.draw(mesh, texture, pose.last(), capture, LIGHT, OverlayTexture.NO_OVERLAY, hidden);
		return capture.vertices;
	}

	private static DynamicBlockModel model(List<DynamicBlockModelElement> elements) {
		EnumMap<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) {
			faces.put(direction, new DynamicBlockModelFace(direction.getAxis().isVertical() ? "top" : "side", null));
		}
		return new DynamicBlockModel(List.of(texture("base", "0"), texture("top", "1"), texture("side", "2"),
				texture("glass", "3")), "side", faces, elements);
	}

	private static DynamicBlockModelElement element(float x0, float y0, float z0, float x1, float y1, float z1,
			String vertical, String horizontal) {
		Map<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) {
			faces.put(direction, new DynamicBlockModelFace(direction.getAxis().isVertical() ? vertical : horizontal, null));
		}
		return new DynamicBlockModelElement(x0, y0, z0, x1, y1, z1, true, faces);
	}

	private static DynamicBlockTexture texture(String id, String key) {
		return new DynamicBlockTexture(id, Integer.toString(Integer.parseInt(key) + 1).repeat(64), new DynamicTextureSpec(
				List.of("101010FF", "80808080", "F0F0F0FF", "00000000"), Collections.nCopies(16, key.repeat(16))));
	}

	/** Posed vertices: x, y, z, u, v, light, normal x, y, z. */
	private static final class Capture implements VertexConsumer {
		final List<float[]> vertices = new ArrayList<>();
		private float[] current;

		@Override public VertexConsumer addVertex(float x, float y, float z) {
			current = new float[] {x, y, z, 0, 0, 0, 0, 0, 0};
			vertices.add(current);
			return this;
		}
		@Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
		@Override public VertexConsumer setColor(int color) { return this; }
		@Override public VertexConsumer setUv(float u, float v) { current[3] = u; current[4] = v; return this; }
		@Override public VertexConsumer setUv1(int u, int v) { return this; }
		@Override public VertexConsumer setUv2(int u, int v) { current[5] = u | v << 16; return this; }
		@Override public VertexConsumer setUv3(float u, float v) { return this; }
		@Override public VertexConsumer setNormal(float x, float y, float z) {
			current[6] = x; current[7] = y; current[8] = z; return this;
		}
		@Override public VertexConsumer setLineWidth(float width) { return this; }
	}
}
