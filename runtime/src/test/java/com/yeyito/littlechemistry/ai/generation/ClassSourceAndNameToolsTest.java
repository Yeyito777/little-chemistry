package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** class_source answers a member lookup in one call; a taken name is refused before any source is written. */
final class ClassSourceAndNameToolsTest {
	@TempDir
	static Path temporaryDirectory;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void classSourceResolvesSimpleNamesFindsMembersAndNamesMovedClasses() throws Exception {
		try (GenerationWorkspace workspace = GenerationWorkspace.open(temporaryDirectory.resolve("class-world"),
				GenerationRequest.recipe(new JsonObject(), null, null))) {
			JsonObject lookup = new JsonObject();
			lookup.addProperty("class", "FluidTags");
			lookup.addProperty("find", "TagKey<Fluid> (WATER|LAVA)");
			lookup.addProperty("context", 1);
			JsonObject found = GeneralistGenerationTools.classSource(workspace, lookup);
			assertEquals("net.minecraft.tags.FluidTags", found.get("class").getAsString());
			assertEquals("reference/classes/net/minecraft/tags/FluidTags.java", found.get("path").getAsString());
			assertEquals(2, found.get("matches").getAsInt());
			String text = found.get("found").getAsString();
			assertTrue(text.contains("WATER") && text.contains("LAVA"), text);
			assertTrue(text.lines().allMatch(line -> line.equals("--") || line.matches("\\d+: .*")), text);
			assertTrue(Files.isRegularFile(workspace.root().resolve(found.get("path").getAsString())));

			JsonObject moved = new JsonObject();
			moved.addProperty("class", "net.minecraft.world.level.material.FluidTags");
			IllegalArgumentException refused = assertThrows(IllegalArgumentException.class,
					() -> GeneralistGenerationTools.classSource(workspace, moved));
			assertTrue(refused.getMessage().contains("FluidTags is net.minecraft.tags.FluidTags"), refused.getMessage());

			JsonObject plain = new JsonObject();
			plain.addProperty("class", "net.minecraft.world.entity.LivingEntity");
			JsonObject path = GeneralistGenerationTools.classSource(workspace, plain);
			assertFalse(path.has("found"));
			assertTrue(path.get("lines").getAsInt() > 1000);
		}
	}

	@Test
	void contractRefusesANameTheWorldAlreadyUses() throws Exception {
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(temporaryDirectory.resolve("name-world"),
				temporaryDirectory.resolve("name-job"))) {
			Files.createDirectories(workspace.root().resolve("existing/items/ember_shard"));
			GeneralistGenerationTools tools = new GeneralistGenerationTools(workspace,
					GenerationRequest.recipe(new JsonObject(), null, null));
			Path selection = workspace.root().resolve(".littlechemistry/result.json");
			Files.createDirectories(selection.getParent());
			Files.writeString(selection, "{\"kind\":\"item\",\"capability\":\"ordinary\",\"displayName\":\"Ember Shard\","
					+ "\"outputCount\":1}");
			JsonObject taken = tools.executeApp("contract", new JsonObject()).output();
			assertFalse(taken.get("ok").getAsBoolean());
			assertTrue(taken.get("message").getAsString().contains("already names content"), taken.toString());
			assertFalse(Files.exists(workspace.root().resolve("items/ember_shard")));

			Files.writeString(selection, "{\"kind\":\"item\",\"capability\":\"ordinary\",\"displayName\":\"Ember Shard Lens\","
					+ "\"outputCount\":1}");
			JsonObject free = tools.executeApp("contract", new JsonObject()).output();
			assertTrue(free.get("ok").getAsBoolean(), free.toString());
		}
	}
}
