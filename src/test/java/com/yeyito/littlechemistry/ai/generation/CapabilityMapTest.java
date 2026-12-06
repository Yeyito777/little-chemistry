package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.DynamicContentType;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

final class CapabilityMapTest {
	@TempDir
	Path temporaryDirectory;

	@BeforeAll
	static void bootstrap() {
		// The entity contract's signatures read game classes whose static setup needs the registries.
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void everyOptionalContractIsInTheMapAndTheIndexSaysWhenToUseIt() {
		Set<String> mapped = CapabilityMap.capabilities().stream().map(CapabilityMap.Capability::path)
				.collect(Collectors.toSet());
		Set<String> kinds = Set.of("item", "block", "armor", "entity", "workstation", "projectile-weapon", "storage",
				"fluid", "enchantment", "rejection", "existing", "alternates");
		for (GenerationContracts.Contract contract : GenerationContracts.documents()) {
			String name = contract.path().substring("reference/contracts/".length(), contract.path().length() - 3);
			if (kinds.contains(name)) continue;
			assertTrue(mapped.contains(contract.path()), contract.path() + " is missing from CapabilityMap");
			assertTrue(GenerationContracts.API_INDEX.contains("- `" + name + ".md`: "), name);
		}
		for (String path : mapped) {
			assertTrue(GenerationContracts.documents().stream().anyMatch(contract -> contract.path().equals(path)),
					path + " is mapped but no such contract is delivered");
		}
	}

	@Test
	void plainRequestsPointToTheirCapabilities() {
		assertMatches("Mana Staff That Shoots Fireballs", "abilities.md");
		assertMatches("Radio That Plays Music", "sounds.md");
		assertMatches("Pet Baby Dragon", "creatures.md");
		assertMatches("Portal To A Crystal World", "dimension.md");
		assertMatches("Glowing Mushroom That Grows In Caves", "worldgen.md", "renderfx.md");
		assertMatches("Reactor Control Panel", "screens.md");
		assertMatches("Copper Pipes", "transport.md", "connections.md");
		assertMatches("Fairy Wings", "players.md");
		assertMatches("Painting Of A Sunset", "art.md");
		assertMatches("Copper Ingot");
		// Whole words only: "glowstone" is not "glow", "using" is not "sing".
		assertMatches("Glowstone Dust Using Kit");
	}

	@Test
	void routingNamesMatchedContractsThenTheKindsUsualOnes() {
		String routing = CapabilityMap.routing("Rideable Giant Snail", "entity");
		assertNotNull(routing);
		assertTrue(routing.contains("`reference/contracts/creatures.md` (rideable:"), routing);
		assertTrue(routing.contains("often also uses: `reference/contracts/sounds.md`"), routing);
		assertFalse(routing.contains("often also uses: `reference/contracts/creatures.md`"), routing);
		assertNull(CapabilityMap.routing("Copper Ingot", "item"));
	}

	@Test
	void recipeIngredientsCountButEngineIdentityDoesNot() {
		JsonObject recipe = JsonParser.parseString("{\"recipeType\":\"crafting\",\"grid\":[\"minecraft:note_block\","
				+ "\"minecraft:jukebox\"],\"cacheDiscriminator\":\"portal\"}").getAsJsonObject();
		GenerationRequest request = GenerationRequest.recipe(recipe, null, null);
		String text = CapabilityMap.requestText(request, "Boombox");
		assertTrue(CapabilityMap.matches(text).keySet().stream().anyMatch(c -> c.contract().equals("sounds.md")));
		assertFalse(CapabilityMap.matches(text).keySet().stream().anyMatch(c -> c.contract().equals("dimension.md")));
	}

	@Test
	void unusedHintOnlyNamesMatchedCapabilitiesTheSourceLacks() {
		String hint = CapabilityMap.unusedHint("Radio That Plays Music", "builder.item(props);");
		assertNotNull(hint);
		assertTrue(hint.contains("sounds.md"), hint);
		assertNull(CapabilityMap.unusedHint("Radio That Plays Music",
				"builder.sounds(DynamicSound.fromJson(\"sounds/radio/song.json\"));"));
		assertNull(CapabilityMap.unusedHint("Copper Ingot", ""));
	}

	@Test
	void contractToolRoutesAFixedEntityAndPreviewHintsAnUnusedCapability() throws Exception {
		Path job = temporaryDirectory.resolve("route-job");
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(temporaryDirectory.resolve("route-world"), job)) {
			GeneralistGenerationTools tools = new GeneralistGenerationTools(workspace,
					GenerationRequest.fixed(DynamicContentType.ENTITY, null, "Pet Baby Dragon", 1, null));
			JsonObject contract = tools.executeApp("contract", new JsonObject()).output();
			assertTrue(contract.get("ok").getAsBoolean(), contract.toString());
			assertTrue(contract.get("optionalContracts").getAsString().contains("creatures.md"), contract.toString());
			assertTrue(contract.get("nextStep").getAsString().contains("reference/API.md"));
		}

		Path itemJob = temporaryDirectory.resolve("route-item-job");
		try (GenerationWorkspace workspace = GenerationWorkspace.testing(temporaryDirectory.resolve("route-item-world"),
				itemJob)) {
			GeneralistGenerationTools tools = new GeneralistGenerationTools(workspace,
					GenerationRequest.recipe(new JsonObject(), null, null));
			Files.createDirectories(itemJob.resolve(".littlechemistry"));
			Files.writeString(itemJob.resolve(".littlechemistry/result.json"),
					"{\"kind\":\"item\",\"capability\":\"ordinary\",\"displayName\":\"Arcane Mana Staff\",\"outputCount\":1}");
			JsonObject contract = tools.executeApp("contract", new JsonObject()).output();
			assertTrue(contract.get("ok").getAsBoolean(), contract.toString());
			assertTrue(contract.get("optionalContracts").getAsString().contains("abilities.md"), contract.toString());
			assertTrue(contract.get("reuseCheck").getAsString().contains(ExistingResultContract.PATH), contract.toString());
		}
	}

	private static void assertMatches(String request, String... expected) {
		List<String> matched = CapabilityMap.matches(request).keySet().stream().map(CapabilityMap.Capability::contract)
				.toList();
		for (String contract : expected) assertTrue(matched.contains(contract), request + " -> " + matched);
		if (expected.length == 0) assertTrue(matched.isEmpty(), request + " -> " + matched);
	}
}
