package com.yeyito.littlechemistry.runtime;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Layering of the runtime (the engine any mod can host) against Little Chemistry's own gameplay code, which lives in
 * the same packages for now: the runtime never names a host class, core engine code reaches the AI layer only
 * through the allowlisted seams, and only client packages or client mixins touch client classes.
 */
class ArchitectureTest {
	private static final Path ROOT = Path.of("src/main/java/com/yeyito/littlechemistry");
	private static final Path RESOURCES = Path.of("src/main/resources");
	private static final Set<String> RUNTIME_CRAFTING = Set.of("ItemIdentity", "GeneratedIngredientMatching",
			"RecipeIngredient", "IngredientRemainders", "WorkstationFamilies", "DynamicWorkstationMenu",
			"WorkstationOpenData", "WorkstationSlot", "WorkstationRecipeSignature", "AiRecipeMenuAccess", "QuickMoveAware",
			"WorkstationRecipeRejection", "RecipeOutputs", "RecipeAlternates", "CraftingIngredientUse",
			"AiWorkstationRecipe", "WorkstationRecipeService", "AnvilAiResult", "RecipeSignature");
	private static final List<String> HOST_DIRECTORIES = List.of("viewer/", "villager/", "space/", "food/", "item/",
			"command/", "client/viewer/", "client/space/", "client/food/", "crafting/display/", "gameplay/");
	private static final Set<String> HOST_CLIENT = Set.of("LittleChemistryClient", "OtherMouseMods",
			"WandCreationScreen", "WandDeletionScreen", "StationScreenButton", "TableItemsClient", "InventoryTweaks");
	private static final Set<String> HOST_NETWORK = Set.of("CreateContentRequestPayload", "DeleteContentRequestPayload",
			"FoodStatsPayload", "OpenCreationScreenPayload", "OpenDeletionScreenPayload", "RecipeTransferPayload",
			"RecipeViewerGivePayload", "RecipeViewerPayload", "SortInventoryPayload", "SpaceEndingPayload",
			"SpacePlanetPayload");
	/** Core engine files that may use the AI layer (generation previews, recipe identity digests, NPC chat). */
	private static final Set<String> CORE_AI_ALLOWED = Set.of("content/DynamicContentManager.java",
			"trait/TraitPreview.java", "levelgen/LevelPreview.java", "crafting/RecipeSignature.java",
			"crafting/RecipeIngredient.java", "crafting/WorkstationRecipeSignature.java", "npc/ExocortexNpcModel.java",
			"runtime/RuntimeBootstrap.java", "host/RuntimeGeneration.java", "host/RuntimeCommands.java");
	private static final Pattern FQCN = Pattern.compile("com\\.yeyito\\.littlechemistry\\.((?:[a-z0-9_]+\\.)*)([A-Z]\\w*)");
	private static final Pattern CLIENT_IMPORT = Pattern.compile(
			"import (?:static )?(net\\.minecraft\\.client|com\\.mojang\\.blaze3d|net\\.fabricmc\\.fabric\\.api\\.client)\\.");

	static boolean isHost(String relative) {
		String[] parts = relative.split("/");
		String name = parts[parts.length - 1].replace(".java", "");
		if (parts.length == 1) return true;
		for (String directory : HOST_DIRECTORIES) if (relative.startsWith(directory)) return true;
		if (parts[0].equals("crafting") && parts.length == 2) return !RUNTIME_CRAFTING.contains(name);
		if (parts[0].equals("inventory")) return name.equals("InventorySorting");
		if (parts[0].equals("client") && parts.length == 2) return HOST_CLIENT.contains(name);
		if (parts[0].equals("network")) return HOST_NETWORK.contains(name);
		return false;
	}

	private static List<String> sources() throws IOException {
		try (Stream<Path> files = Files.walk(ROOT)) {
			return files.filter(path -> path.toString().endsWith(".java"))
					.map(path -> ROOT.relativize(path).toString().replace('\\', '/')).sorted().toList();
		}
	}

	/** Source without comments, string and char literals (text blocks included). */
	static String code(String relative) throws IOException {
		String source = Files.readString(ROOT.resolve(relative));
		StringBuilder code = new StringBuilder(source.length());
		int index = 0;
		while (index < source.length()) {
			char c = source.charAt(index);
			if (source.startsWith("//", index)) {
				int end = source.indexOf('\n', index);
				index = end < 0 ? source.length() : end;
			} else if (source.startsWith("/*", index)) {
				int end = source.indexOf("*/", index + 2);
				index = end < 0 ? source.length() : end + 2;
			} else if (source.startsWith("\"\"\"", index)) {
				int end = source.indexOf("\"\"\"", index + 3);
				while (end > 0 && source.charAt(end - 1) == '\\') end = source.indexOf("\"\"\"", end + 1);
				index = end < 0 ? source.length() : end + 3;
				code.append("\"\"");
			} else if (c == '"' || c == '\'') {
				int at = index + 1;
				while (at < source.length() && source.charAt(at) != c) at += source.charAt(at) == '\\' ? 2 : 1;
				index = at + 1;
				code.append(c).append(c);
			} else {
				code.append(c);
				index++;
			}
		}
		return code.toString();
	}

	@Test
	void runtimeNeverNamesHostClasses() throws IOException {
		List<String> all = sources();
		Set<String> hosts = new HashSet<>();
		for (String file : all) if (isHost(file)) hosts.add(file);
		List<String> violations = new ArrayList<>();
		for (String file : all) {
			if (hosts.contains(file)) continue;
			String code = code(file);
			Matcher matcher = FQCN.matcher(code);
			while (matcher.find()) {
				String target = matcher.group(1).replace('.', '/') + matcher.group(2) + ".java";
				if (hosts.contains(target)) violations.add(file + " -> " + target);
			}
			String directory = file.contains("/") ? file.substring(0, file.lastIndexOf('/') + 1) : "";
			for (String host : hosts) {
				if (!host.startsWith(directory) || host.substring(directory.length()).contains("/")) continue;
				String name = host.substring(directory.length()).replace(".java", "");
				if (Pattern.compile("\\b" + name + "\\b").matcher(code).find()) violations.add(file + " -> " + host);
			}
			if (Pattern.compile("\\bLittleChemistry\\b").matcher(code).find()) violations.add(file + " -> LittleChemistry");
		}
		assertEquals(List.of(), violations, "runtime code must reach host code through host API seams");
	}

	@Test
	void coreReachesTheAiLayerOnlyThroughAllowedSeams() throws IOException {
		List<String> violations = new ArrayList<>();
		for (String file : sources()) {
			if (isHost(file) || file.startsWith("ai/") || CORE_AI_ALLOWED.contains(file)) continue;
			if (code(file).contains("com.yeyito.littlechemistry.ai.")) violations.add(file);
		}
		assertEquals(List.of(), violations);
	}

	@Test
	void onlyClientCodeImportsClientClasses() throws IOException {
		Set<String> clientMixins = new HashSet<>();
		try (Stream<Path> configs = Files.list(RESOURCES)) {
			for (Path config : configs.filter(path -> path.toString().endsWith(".mixins.json")).toList()) {
				JsonObject root = JsonParser.parseString(Files.readString(config)).getAsJsonObject();
				String prefix = root.get("package").getAsString().replace("com.yeyito.littlechemistry.", "")
						.replace('.', '/') + "/";
				if (root.has("client")) {
					for (JsonElement mixin : root.getAsJsonArray("client")) {
						clientMixins.add(prefix + mixin.getAsString().replace('.', '/') + ".java");
					}
				}
			}
		}
		List<String> violations = new ArrayList<>();
		for (String file : sources()) {
			if (List.of(file.split("/")).contains("client") || clientMixins.contains(file)) continue;
			if (CLIENT_IMPORT.matcher(Files.readString(ROOT.resolve(file))).find()) violations.add(file);
		}
		assertEquals(List.of(), violations);
	}

	@Test
	void hostAndRuntimeMixinsAreSeparate() throws IOException {
		JsonObject host = JsonParser.parseString(Files.readString(RESOURCES.resolve("little_chemistry.gameplay.mixins.json")))
				.getAsJsonObject();
		assertTrue(host.get("package").getAsString().startsWith("com.yeyito.littlechemistry.gameplay"));
	}
}
