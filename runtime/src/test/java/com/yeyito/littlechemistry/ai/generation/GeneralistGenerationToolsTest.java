package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.crafting.WorkstationRecipeRejection;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class GeneralistGenerationToolsTest {
	@TempDir
	Path temporaryDirectory;

	/** Contract digests read game classes; Gradle may run this class first (previous failures go first). */
	@org.junit.jupiter.api.BeforeAll
	static void bootstrapMinecraft() {
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	@Test
	void javaIdentityIsSafeForDigitLeadingAndKeywordRuntimeIds() {
		for (String identifier : Set.of("2_solution", "class", "record", "ordinary_name")) {
			assertTrue(GenerationWorkspace.javaPackageSegment(identifier).matches("[A-Za-z_$][A-Za-z0-9_$]*"));
			assertTrue(GenerationWorkspace.className(identifier).matches("[A-Za-z_$][A-Za-z0-9_$]*"));
		}
	}

	@Test
	void recipeItemReferencesAreSuppliedAsPngFilesIncludingEquipmentLayers() throws Exception {
		JsonObject recipe = JsonParser.parseString("""
				{"grid":[{"itemId":"minecraft:leather_helmet"},
				         {"itemId":"minecraft:golden_chestplate"}]}
				""").getAsJsonObject();

		RecipeVisualReferences.Bundle references = RecipeVisualReferences.forRequest(recipe);
		String section = references.promptSection(temporaryDirectory);

		assertTrue(section.contains("## Recipe ingredient artwork"));
		assertTrue(section.contains("item/leather_helmet,"));
		assertTrue(section.contains("item/leather_helmet_overlay"));
		assertTrue(section.contains("entity/equipment/humanoid/leather"));
		assertTrue(section.contains("item/golden_chestplate"));
		assertTrue(section.contains("entity/equipment/humanoid/gold"));
		assertTrue(Files.isRegularFile(temporaryDirectory.resolve("reference/vanilla/item/leather_helmet.png")));
		assertTrue(Files.isRegularFile(temporaryDirectory.resolve("reference/vanilla/item/leather_helmet@16x.png")));
		assertFalse(section.contains("\"rows\""));
		assertFalse(section.contains("\"palette\""));
		assertTrue(references.digest().matches("[a-f0-9]{64}"));
	}

	@Test
	void textureToolsRejectAliasesTraversalAndNonArmorReferenceReceipts() throws Exception {
		Path world = temporaryDirectory.resolve("canonical-world");
		Path job = temporaryDirectory.resolve("canonical-job");
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(world, job)) {
			GeneralistGenerationTools tools = new GeneralistGenerationTools(workspace,
					GenerationRequest.fixed(DynamicContentType.ITEM, null, "Canonical Item", 1, null));

			for (String path : List.of(
					"reference/./vanilla/item/diamond_chestplate.json",
					"reference/vanilla//item/diamond_chestplate.json",
					"reference/vanilla/../../request.json",
					job.resolve("reference/vanilla/item/diamond_chestplate.json").toString())) {
				JsonObject arguments = new JsonObject();
				arguments.addProperty("path", path);
				var result = tools.executeApp("read_texture", arguments);
				assertFalse(result.output().get("ok").getAsBoolean(), path + ": " + result.output());
			}
			JsonObject elytra = new JsonObject();
			elytra.addProperty("path", "reference/vanilla/item/elytra.json");
			JsonObject humanoid = new JsonObject();
			humanoid.addProperty("path", "reference/vanilla/entity/equipment/humanoid/diamond.json");
			assertTrue(tools.executeApp("read_texture", elytra).output().get("ok").getAsBoolean());
			assertTrue(tools.executeApp("read_texture", humanoid).output().get("ok").getAsBoolean());
			JsonObject leggings = new JsonObject();
			leggings.addProperty("path", "reference/vanilla/item/diamond_leggings.json");
			assertTrue(tools.executeApp("read_texture", leggings).output().get("ok").getAsBoolean());
			JsonObject leggingsLayer = new JsonObject();
			leggingsLayer.addProperty("path", "reference/vanilla/entity/equipment/humanoid_leggings/diamond.json");
			assertTrue(tools.executeApp("read_texture", leggingsLayer).output().get("ok").getAsBoolean());
		}
	}

	@Test
	void largeVanillaUvSheetsExportAsPngsWithTextualTilesOnRequest() throws Exception {
		Path world = temporaryDirectory.resolve("large-reference-world");
		Path job = temporaryDirectory.resolve("large-reference-job");
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(world, job)) {
			GeneralistGenerationTools tools = new GeneralistGenerationTools(workspace,
					GenerationRequest.fixed(DynamicContentType.ITEM, null, "Boat Study", 1, null));
			JsonObject arguments = new JsonObject();
			arguments.addProperty("path", "reference/vanilla/entity/boat/oak.json");

			JsonObject output = tools.executeApp("read_texture", arguments).output();

			assertTrue(output.get("ok").getAsBoolean(), output.toString());
			assertEquals("reference/vanilla/entity/boat/oak.png", output.get("png").getAsString());
			assertEquals("reference/vanilla/entity/boat/oak@2x.png", output.get("view").getAsString());
			assertTrue(Files.isRegularFile(workspace.root().resolve("reference/vanilla/entity/boat/oak@2x.png")));
			assertFalse(output.has("indexed"));

			arguments.addProperty("path", "reference/vanilla/entity/boat/oak.png");
			arguments.addProperty("rows", true);
			JsonObject indexed = tools.executeApp("read_texture", arguments).output();
			assertTrue(indexed.get("ok").getAsBoolean(), indexed.toString());
			JsonObject text = indexed.getAsJsonObject("indexed");
			assertEquals(2, text.getAsJsonArray("tiles").size());
			for (var tile : text.getAsJsonArray("tiles")) {
				assertTrue(tile.getAsJsonObject().has("palette"));
				assertTrue(tile.getAsJsonObject().has("rows"));
			}
		}
	}

	@Test
	void verifyAcceptsACompleteWorkstationRejectionWithoutGeneratedSource() throws Exception {
		Path world = temporaryDirectory.resolve("rejection-world");
		Path job = temporaryDirectory.resolve("rejection-job");
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(world, job)) {
			Files.createDirectories(job.resolve(".littlechemistry"));
			Files.writeString(job.resolve(".littlechemistry/result.json"), """
					{"kind":"rejection","category":"workstation_too_weak",
					 "description":"This workstation is too weak to shape that spell safely."}
					""");
			JsonObject context = JsonParser.parseString("""
					{"workstation":{"primaryOutput":{"id":"result","capacity":64}}}
					""").getAsJsonObject();
			JsonObject schema = JsonParser.parseString("""
					{"type":"object","properties":{},"required":[],"additionalProperties":false}
					""").getAsJsonObject();
			GeneralistGenerationTools tools = new GeneralistGenerationTools(workspace,
					GenerationRequest.recipe(context, "Use the correct workstation.", schema));

			var result = tools.executeApp("verify", new JsonObject());

			assertTrue(result.output().get("ok").getAsBoolean());
			assertEquals("rejection", result.output().get("kind").getAsString());
			assertEquals(WorkstationRecipeRejection.Category.WORKSTATION_TOO_WEAK,
					result.rejection().category());
			assertTrue(result.verified() == null);
		}
	}

	@Test
	void ordinaryRecipeCannotUseAWorkstationRejection() throws Exception {
		Path world = temporaryDirectory.resolve("ordinary-world");
		Path job = temporaryDirectory.resolve("ordinary-job");
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(world, job)) {
			Files.createDirectories(job.resolve(".littlechemistry"));
			Files.writeString(job.resolve(".littlechemistry/result.json"), """
					{"kind":"rejection","category":"workstation_too_weak",
					 "description":"This workstation is too weak for the requested transformation."}
					""");
			GeneralistGenerationTools tools = new GeneralistGenerationTools(workspace,
					GenerationRequest.recipe(new JsonObject(), null, null));

			var result = tools.executeApp("verify", new JsonObject());

			assertFalse(result.output().get("ok").getAsBoolean());
			assertTrue(result.output().get("message").getAsString().contains("Only workstation recipes"));
		}
	}

	@Test
	void focusedContractsAreMaterializedInEveryGenerationJob() throws Exception {
		Path world = temporaryDirectory.resolve("contract-reference-world");
		for (int job = 0; job < 2; job++) {
			try (GenerationWorkspace workspace = GenerationWorkspace.open(world,
					GenerationRequest.recipe(new JsonObject(), null, null))) {
				assertTrue(Files.readString(workspace.root().resolve("reference/API.md"))
						.contains("Choose the result first: write `.littlechemistry/result.json`"));
				for (GenerationContracts.Contract contract : GenerationContracts.documents()) {
					Path materialized = workspace.root().resolve(contract.path());
					assertTrue(Files.isRegularFile(materialized), contract.path());
					// live.md also ends with the generated Live API signatures.
					assertTrue(Files.readString(materialized).startsWith(HostText.render(contract.content(), any -> true)),
							contract.path());
				}
			}
		}
	}

	@Test
	void contractReturnsOnlyTheSelectedCapabilitysContract() throws Exception {
		for (var scenario : List.of(
				List.of("item", "storage", "reference/contracts/storage.md", "DynamicStorageSpec", "context.firework"),
				List.of("item", "projectile_weapon", "reference/contracts/projectile-weapon.md", "context.firework",
						"DynamicStorageSpec"),
				List.of("helmet", "armor", "reference/contracts/armor.md", "armorRig(rig, skin)",
						"DynamicWorkstationParticles"))) {
			Path world = temporaryDirectory.resolve("subtype-world-" + scenario.get(1));
			Path job = temporaryDirectory.resolve("subtype-job-" + scenario.get(1));
			try (GenerationWorkspace workspace = GenerationWorkspace.testing(world, job)) {
				GeneralistGenerationTools tools = new GeneralistGenerationTools(workspace,
						GenerationRequest.recipe(new JsonObject(), null, null));
				select(job, "{\"kind\":\"" + scenario.get(0) + "\",\"capability\":\"" + scenario.get(1)
						+ "\",\"displayName\":\"Focused Thing\",\"outputCount\":1}");

				JsonObject contract = tools.executeApp("contract", new JsonObject()).output();

				assertTrue(contract.get("ok").getAsBoolean(), contract.toString());
				assertEquals(scenario.get(2), contract.get("contractPath").getAsString());
				assertTrue(contract.get("contract").getAsString().contains(scenario.get(3)));
				assertFalse(contract.get("contract").getAsString().contains(scenario.get(4)));
				assertTrue(contract.has("sourceFiles"));
			}
		}
	}

	@Test
	void contractWithoutASelectionAsksForOne() throws Exception {
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(temporaryDirectory.resolve("none-world"),
				temporaryDirectory.resolve("none-job"))) {
			JsonObject output = new GeneralistGenerationTools(workspace,
					GenerationRequest.recipe(new JsonObject(), null, null)).executeApp("contract", new JsonObject()).output();
			assertFalse(output.get("ok").getAsBoolean());
			assertEquals("NO_SELECTION", output.get("code").getAsString());
		}
	}

	@Test
	void fixedArmorIgnoresAnIncidentalResultFile() throws Exception {
		Path job = temporaryDirectory.resolve("fixed-known-job");
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(temporaryDirectory.resolve("fixed-known-world"),
				job)) {
			GeneralistGenerationTools tools = new GeneralistGenerationTools(workspace,
					GenerationRequest.fixed(DynamicContentType.ARMOR,
							com.yeyito.littlechemistry.content.DynamicArmorSlot.HEAD, "Known Crown", 1, null));
			select(job, "{\"kind\":\"workstation\",\"capability\":\"workstation\"}");

			JsonObject contract = tools.executeApp("contract", new JsonObject()).output();

			assertTrue(contract.get("ok").getAsBoolean(), contract.toString());
			assertEquals("reference/contracts/armor.md", contract.get("contractPath").getAsString());
			assertTrue(contract.get("signatures").getAsString().contains("record DynamicArmorProperties("));
		}
	}

	@Test
	void workstationRejectionContractHasNoLiveOrParticleDirections() throws Exception {
		Path job = temporaryDirectory.resolve("terminal-rejection-job");
		var schema = JsonParser.parseString(
				"{\"type\":\"object\",\"properties\":{},\"required\":[],\"additionalProperties\":false}")
				.getAsJsonObject();
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(
				temporaryDirectory.resolve("terminal-rejection-world"), job)) {
			GeneralistGenerationTools tools = new GeneralistGenerationTools(workspace,
					GenerationRequest.recipe(new JsonObject(), "Results are modest utilities.", schema));
			select(job, "{\"kind\":\"rejection\",\"category\":\"workstation_too_weak\","
					+ "\"description\":\"This workstation is too weak to stabilize that transformation.\"}");

			JsonObject contract = tools.executeApp("contract", new JsonObject()).output();

			assertEquals("reference/contracts/rejection.md", contract.get("contractPath").getAsString());
			assertFalse(contract.has("liveContractPath"));
			assertFalse(contract.has("nextStep"));
		}
	}

	private static void select(Path job, String json) throws java.io.IOException {
		Files.createDirectories(job.resolve(".littlechemistry"));
		Files.writeString(job.resolve(".littlechemistry/result.json"), json);
	}

}
