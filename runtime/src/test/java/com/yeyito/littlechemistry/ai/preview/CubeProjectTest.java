package com.yeyito.littlechemistry.ai.preview;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.DynamicBlockElementRotation;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockModelElement;
import com.yeyito.littlechemistry.content.DynamicBlockModelFace;
import com.yeyito.littlechemistry.content.DynamicBlockModelRepair;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicBlockUv;
import com.yeyito.littlechemistry.content.DynamicTextureAsset;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

final class CubeProjectTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	private static DynamicBlockTexture texture(String id, String colour) throws Exception {
		List<String> rows = new ArrayList<>(Collections.nCopies(16, "0101010101010101"));
		DynamicTextureSpec spec = new DynamicTextureSpec(List.of(colour, "222222FF"), rows);
		return new DynamicBlockTexture(id, DynamicTextureAsset.sha256(spec.renderPng()), spec);
	}

	private static DynamicBlockModelElement box(float x0, float y0, float z0, float x1, float y1, float z1, String tex) {
		Map<Direction, DynamicBlockModelFace> faces = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) faces.put(direction, new DynamicBlockModelFace(tex, null));
		return new DynamicBlockModelElement(x0, y0, z0, x1, y1, z1, true, faces);
	}

	/** A body with a flush band (flickers) and a whole texture squeezed onto a thin flue (stretched). */
	private static DynamicBlockModel flawed() throws Exception {
		Map<Direction, DynamicBlockModelFace> flue = new EnumMap<>(Direction.class);
		for (Direction direction : Direction.values()) {
			flue.put(direction, new DynamicBlockModelFace("flue", new DynamicBlockUv(0, 0, 16, 16)));
		}
		List<DynamicBlockModelElement> elements = List.of(box(2, 0, 2, 14, 12, 14, "body"),
				box(2, 4, 2, 14, 8, 3, "band"), new DynamicBlockModelElement(6, 4, 6, 10, 16, 10, false, flue),
				box(4, 12, 4, 6, 13, 6, "band").rotated(DynamicBlockElementRotation.axis('y', 30)));
		return new DynamicBlockModel(List.of(texture("body", "8A8A8AFF"), texture("band", "B07040FF"),
				texture("flue", "505050FF"), texture("body_active", "C0A040FF")), "body",
				com.yeyito.littlechemistry.ai.generation.GeneratedContentApi.uniformFaces("body"), elements);
	}

	@Test
	void writesTheModelAsMinecraftReadsIt(@TempDir Path root) throws Exception {
		var written = CubeProject.writeBlock(root, "kiln", "Kiln", DynamicBlockShape.CUSTOM, flawed(), null);
		assertEquals(List.of("little_chemistry:kiln"), written.blocks());
		Path assets = root.resolve("assets/little_chemistry");
		JsonObject model = JsonParser.parseString(Files.readString(assets.resolve("models/block/kiln.json")))
				.getAsJsonObject();
		assertEquals(4, model.getAsJsonArray("elements").size());
		JsonObject band = model.getAsJsonArray("elements").get(1).getAsJsonObject();
		// the default crop is written out, so cube draws what Little Chemistry draws
		assertEquals("[2.0,8.0,14.0,12.0]", band.getAsJsonObject("faces").getAsJsonObject("south").get("uv").toString());
		assertEquals("little_chemistry:block/kiln/band", model.getAsJsonObject("textures").get("band").getAsString());
		JsonObject rotation = model.getAsJsonArray("elements").get(3).getAsJsonObject().getAsJsonObject("rotation");
		assertEquals(30, rotation.get("y").getAsFloat(), 1e-5);
		// body_active is a visual state: its own model swaps the texture in, picked by visual=active
		JsonObject blockstate = JsonParser.parseString(Files.readString(assets.resolve("blockstates/kiln.json")))
				.getAsJsonObject().getAsJsonObject("variants");
		assertTrue(blockstate.has("visual=base") && blockstate.has("visual=active"), blockstate.toString());
		JsonObject active = JsonParser.parseString(Files.readString(assets.resolve("models/block/kiln_active.json")))
				.getAsJsonObject();
		assertEquals("little_chemistry:block/kiln/body_active",
				active.getAsJsonObject("textures").get("body").getAsString());
		assertTrue(Files.isRegularFile(assets.resolve("textures/block/kiln/flue.png")));
		assertTrue(Files.isRegularFile(assets.resolve("items/kiln.json")));
	}

	/** With the cube tool on this machine, its check finds both defects before the repair and none after. */
	@Test
	void cubeFindsTheDefectsAndTheRepairClearsThem(@TempDir Path root) throws Exception {
		Path binary = CubeCheck.binary();
		if (binary == null) {
			Path known = Path.of(System.getProperty("user.home"), "Workspace/exocortex/helper-tools/cube/cube");
			binary = Files.isExecutable(known) ? known : null;
		}
		assumeTrue(binary != null, "cube is not installed");
		DynamicBlockModel model = flawed();
		CubeProject.writeBlock(root, "kiln", "Kiln", DynamicBlockShape.CUSTOM, model, null);
		var before = CubeCheck.run(binary, root);
		assertTrue(before.problems().stream().anyMatch(line -> line.contains("z-fighting")), before.problems().toString());
		assertTrue(before.problems().stream().anyMatch(line -> line.contains("stretched texels")),
				before.problems().toString());
		var repaired = DynamicBlockModelRepair.repair(model);
		assertTrue(repaired.report().changed());
		CubeProject.writeBlock(root, "kiln", "Kiln", DynamicBlockShape.CUSTOM, repaired.value(), null);
		var after = CubeCheck.run(binary, root);
		assertFalse(after.problems().stream().anyMatch(line -> line.contains("z-fighting")
				|| line.contains("stretched texels")), after.problems().toString());
		assertTrue(after.check().contains("0 errors"), after.check());
	}
}
