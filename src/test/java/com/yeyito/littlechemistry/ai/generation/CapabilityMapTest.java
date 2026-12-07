package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.DynamicBreakingPower;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicHeldType;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicItemType;
import com.yeyito.littlechemistry.content.DynamicRarity;
import com.yeyito.littlechemistry.content.DynamicTool;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import net.minecraft.world.item.Rarity;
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
			if (CapabilityMap.unindexed(name + ".md")) {
				assertTrue(GenerationContracts.documents().stream().anyMatch(other -> other.content()
						.contains("`" + name + ".md`")), name + " is unindexed but no contract points to it");
				continue;
			}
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
		assertMatches("Portal To An Eerie Humming Void", "dimension.md", "atmosphere.md");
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

	@Test
	void recipeRoutingReadsIngredientNamesNotAnInventedIngredientsProse() {
		JsonObject recipe = JsonParser.parseString("{\"recipeType\":\"crafting\",\"grid\":[{\"slot\":0,"
				+ "\"itemId\":\"little_chemistry:dynamic_tool\",\"displayName\":\"Induction Blade\"}],"
				+ "\"dynamicIngredients\":[{\"displayName\":\"Induction Blade\",\"description\":\"Draws power from "
				+ "copper cable in the rain.\",\"gameplayProperties\":{\"note\":\"portal\"}}]}").getAsJsonObject();
		GenerationRequest request = GenerationRequest.recipe(recipe, null, null);
		List<String> routed = CapabilityMap.matches(CapabilityMap.requestText(request, "Induction Coilgun")).keySet()
				.stream().map(CapabilityMap.Capability::contract).toList();
		assertTrue(routed.contains("sounds.md"), routed.toString());
		assertFalse(routed.contains("transport.md"), routed.toString());
		assertFalse(routed.contains("weather.md"), routed.toString());
		assertFalse(routed.contains("dimension.md"), routed.toString());
	}

	@Test
	void previewHintsFromTheResultsOwnWordsNotItsIngredients() {
		JsonObject recipe = JsonParser.parseString("{\"recipeType\":\"crafting\",\"grid\":[{\"slot\":0,"
				+ "\"displayName\":\"Oak Sapling\"},{\"slot\":1,\"displayName\":\"Iron Axe\"}]}").getAsJsonObject();
		GenerationRequest request = GenerationRequest.recipe(recipe, null, null);
		assertNull(CapabilityMap.unusedHint(CapabilityMap.resultText(request, "Timberfell Axe", null),
				"builder.item(props);"));
		String hint = CapabilityMap.unusedHint(CapabilityMap.resultText(request, "Apple Sapling", null),
				"builder.block(props);");
		assertNotNull(hint);
		assertTrue(hint.contains("worldgen.md"), hint);
		// A description's passing words (a storm, gears) are not what the result is.
		assertNull(CapabilityMap.unusedHint(CapabilityMap.resultText(request, "Steel Ingot", null),
				"builder.item(props);"));
	}

	@Test
	void contentHintNamesASignatureSoundAndAMissingCarriedLight() {
		GeneratedContentSpec crossbow = item(new DynamicItemProperties(DynamicItemType.ITEM, DynamicHeldType.CROSSBOW, 1,
				Rarity.COMMON, false, 1, 0.0, DynamicTool.NONE, DynamicBreakingPower.NONE, 1.0F, 0.0, 4.0, 0, 0, 0,
				null, null), "A crossbow.");
		String hint = CapabilityMap.contentHint(crossbow, "Coilgun A crossbow.", "");
		assertNotNull(hint);
		assertTrue(hint.contains("sounds.md") && hint.contains("firing it"), hint);
		assertNull(CapabilityMap.contentHint(crossbow, "Coilgun",
				"builder.sounds(DynamicSound.fromJson(\"sounds/coilgun/fire.json\"));"));

		GeneratedContentSpec pick = item(DynamicItemProperties.ordinary(1, Rarity.COMMON, false, 0, 0),
				"A red-hot pick.");
		hint = CapabilityMap.contentHint(pick, "Magma Pickaxe A red-hot pick.", "");
		assertNotNull(hint);
		assertTrue(hint.contains("screen-fx.md") && hint.contains("\"magma\""), hint);
		assertNull(CapabilityMap.contentHint(pick, "Magma Pickaxe",
				"builder.fx(DynamicFxSpec.light(DynamicLightSpec.of(12)));"));

		GeneratedContentSpec ingot = item(DynamicItemProperties.ordinary(64, Rarity.COMMON, false, 0, 0), "An ingot.");
		assertNull(CapabilityMap.contentHint(ingot, "Steel Ingot An ingot.", ""));
	}

	private static GeneratedContentSpec item(DynamicItemProperties properties, String description) {
		return GeneratedContentBuilder.create().texture(com.yeyito.littlechemistry.content.DynamicAlchemyTest.icon(16))
				.item(properties).rarity(DynamicRarity.COMMON).description(description)
				.build("public final class GeneratedBehaviorImpl implements "
						+ "com.yeyito.littlechemistry.behavior.DynamicBehavior { public GeneratedBehaviorImpl() {} }");
	}

	private static void assertMatches(String request, String... expected) {
		List<String> matched = CapabilityMap.matches(request).keySet().stream().map(CapabilityMap.Capability::contract)
				.toList();
		for (String contract : expected) assertTrue(matched.contains(contract), request + " -> " + matched);
		if (expected.length == 0) assertTrue(matched.isEmpty(), request + " -> " + matched);
	}
}
