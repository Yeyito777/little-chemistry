package com.yeyito.littlechemistry.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicElementPlates;
import net.minecraft.SharedConstants;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Old definitions must load, re-encode to the same JSON, and bake exactly as the 5.4.0 renderer did. Uses a committed
 * slice of the live world; set {@code -Dlc.compat.content=/path/dynamic-content.json} to run against a full copy.
 */
final class DynamicVisualCompatibilityTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	private static List<byte[]> payloads() throws Exception {
		List<byte[]> result = new ArrayList<>();
		try (InputStream input = DynamicVisualCompatibilityTest.class.getResourceAsStream(
				"/little_chemistry/visual-compat-fixture.json")) {
			assertNotNull(input);
			result.add(input.readAllBytes());
		}
		String full = System.getProperty("lc.compat.content", System.getenv("LC_COMPAT_CONTENT"));
		if (full != null && Files.exists(Path.of(full))) result.add(Files.readAllBytes(Path.of(full)));
		return result;
	}

	@Test
	void liveDefinitionsDecodeAndReencodeUnchanged() throws Exception {
		for (byte[] payload : payloads()) {
			JsonObject root = JsonParser.parseString(new String(payload, StandardCharsets.UTF_8)).getAsJsonObject();
			var decoded = DynamicContentJson.decode(payload);
			assertEquals(root.getAsJsonArray("definitions").size(), decoded.definitions().size());
			for (int index = 0; index < decoded.definitions().size(); index++) {
				JsonObject original = root.getAsJsonArray("definitions").get(index).getAsJsonObject();
				JsonObject reencoded = DynamicContentJson.encodeDefinition(decoded.definitions().get(index));
				for (String key : original.keySet()) {
					// Compare serialized text: floats re-read as doubles differ in JsonElement equality but not on disk.
					assertEquals(original.get(key).toString(), String.valueOf(reencoded.get(key)),
							"definition " + original.get("name").getAsString() + " re-encodes '" + key + "' differently");
				}
				assertEquals(original.keySet(), reencoded.keySet(), original.get("name").getAsString());
			}
		}
	}

	private static boolean shaped(com.yeyito.littlechemistry.content.DynamicBlockModel model,
			List<DynamicBlockModelElement> elements) {
		return elements.stream().anyMatch(element -> DynamicElementPlates.plate(element,
				id -> model.findTexture(id) == null ? null : model.findTexture(id).texture()) != null);
	}

	@Test
	void legacyBlockAndEntityGeometryBakesIdentically() throws Exception {
		int checked = 0;
		int plated = 0;
		for (byte[] payload : payloads()) {
			for (DynamicContentDefinition definition : DynamicContentJson.decode(payload).definitions()) {
				var model = definition.blockModel() != null ? definition.blockModel()
						: definition.entityModel() != null ? definition.entityModel().geometry() : null;
				if (model == null) continue;
				// Shaped elements intentionally draw differently now: thin cut-outs as extruded plates, floating caps
				// hidden, coplanar sides parted (DynamicPlateExtrusionTest, DynamicBoxShapingTest).
				if (shaped(model, model.elements())) {
					plated++;
					continue;
				}
				DynamicBlockShape shape = definition.block() != null ? definition.block().shape() : DynamicBlockShape.CUSTOM;
				for (var texture : model.textures()) {
					Recorder current = new Recorder();
					Recorder legacy = new Recorder();
					PoseStack.Pose pose = new PoseStack().last();
					DynamicBlockModelRenderer.render(shape, model, texture.id(), pose, current, 0xF000F0, 0, true, true, true, true);
					LegacyBlockModelRendererReference.render(shape, model, texture.id(), pose, legacy, 0xF000F0, 0,
							true, true, true, true);
					assertEquals(legacy.calls, current.calls, definition.name() + " texture " + texture.id());
					if (definition.block() != null && definition.block().assembly() != null) {
						for (var variant : definition.block().assembly().variants()) {
							for (var cell : variant.cells()) {
								if (shaped(model, cell.elements())) {
									plated++;
									continue;
								}
								Recorder cellCurrent = new Recorder();
								Recorder cellLegacy = new Recorder();
								DynamicBlockModelRenderer.renderElements(model, cell.elements(), texture.id(), pose, cellCurrent,
										new int[] {1, 2, 3, 4, 5, 6}, 0);
								LegacyBlockModelRendererReference.renderElements(cell.elements(), texture.id(), pose,
										cellLegacy, new int[] {1, 2, 3, 4, 5, 6}, 0);
								assertEquals(cellLegacy.calls, cellCurrent.calls, definition.name() + " assembly");
							}
						}
					}
					checked++;
				}
			}
		}
		assertTrue(checked > 8 && plated > 0, "checked " + checked + ", plates " + plated);
	}

	@Test
	void legacyArmorPartsStillBuildOnHumanoidAnchors() throws Exception {
		var selected = new HumanoidModel<HumanoidRenderState>(LayerDefinition.create(
				HumanoidModel.createMesh(CubeDeformation.NONE, 0), 64, 32).bakeRoot());
		int checked = 0;
		for (byte[] payload : payloads()) {
			for (DynamicContentDefinition definition : DynamicContentJson.decode(payload).definitions()) {
				if (definition.armorGeometry() == null) continue;
				var model = DynamicArmorModels.build(definition.armorGeometry(), null, selected);
				model.setupAnim(new HumanoidRenderState());
				for (var part : definition.armorGeometry().parts()) {
					assertTrue(model.root().getAllParts().stream().anyMatch(candidate -> !candidate.isEmpty()));
					assertNotNull(model.root().createPartLookup().apply("little_chemistry_" + part.id()));
				}
				checked++;
			}
		}
		assertTrue(checked > 0);
	}

	/** Records every vertex attribute call so two renderers can be compared exactly. */
	private static final class Recorder implements VertexConsumer {
		final List<String> calls = new ArrayList<>();

		@Override public VertexConsumer addVertex(float x, float y, float z) { calls.add("v" + x + "," + y + "," + z); return this; }
		@Override public VertexConsumer setColor(int r, int g, int b, int a) { calls.add("c" + r + g + b + a); return this; }
		@Override public VertexConsumer setColor(int color) { calls.add("c" + color); return this; }
		@Override public VertexConsumer setUv(float u, float v) { calls.add("t" + u + "," + v); return this; }
		@Override public VertexConsumer setUv1(int u, int v) { calls.add("o" + u + "," + v); return this; }
		@Override public VertexConsumer setUv2(int u, int v) { calls.add("l" + u + "," + v); return this; }
		@Override public VertexConsumer setUv3(float u, float v) { calls.add("g" + u + "," + v); return this; }
		@Override public VertexConsumer setNormal(float x, float y, float z) { calls.add("n" + x + "," + y + "," + z); return this; }
		@Override public VertexConsumer setLineWidth(float width) { return this; }
	}
}
