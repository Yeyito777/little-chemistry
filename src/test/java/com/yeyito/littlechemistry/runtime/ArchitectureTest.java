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
 * Layering of the runtime (subproject {@code :runtime}, the engine any mod can host) against Little Chemistry's own
 * gameplay code (the root project), which share packages: every file sits in its own module, the runtime never names
 * a host class, core engine code reaches the AI layer only through the allowlisted seams, only client packages or
 * client mixins touch client classes, and no resource path ships in both jars.
 */
class ArchitectureTest {
	private static final Path HOST_ROOT = Path.of("src/main/java/com/yeyito/littlechemistry");
	private static final Path RUNTIME_ROOT = Path.of("runtime/src/main/java/com/yeyito/littlechemistry");
	private static final Path HOST_RESOURCES = Path.of("src/main/resources");
	private static final Path RUNTIME_RESOURCES = Path.of("runtime/src/main/resources");
	/** Files both jars carry: each jar's own metadata, and lang and tag files the game merges across packs. */
	private static final Set<String> MERGED_RESOURCES = Set.of("fabric.mod.json", "assets/little_chemistry/lang/en_us.json",
			"data/minecraft/tags/block/mineable/axe.json", "data/minecraft/tags/block/mineable/pickaxe.json");
	private static final Set<String> RUNTIME_CRAFTING = Set.of("ItemIdentity", "GeneratedIngredientMatching",
			"RecipeIngredient", "IngredientRemainders", "WorkstationFamilies", "DynamicWorkstationMenu",
			"WorkstationOpenData", "WorkstationSlot", "WorkstationRecipeSignature", "AiRecipeMenuAccess", "QuickMoveAware",
			"WorkstationRecipeRejection", "RecipeOutputs", "RecipeAlternates", "CraftingIngredientUse",
			"AiWorkstationRecipe", "WorkstationRecipeService", "AnvilAiResult", "RecipeSignature");
	private static final List<String> HOST_DIRECTORIES = List.of("viewer/", "space/", "food/", "item/",
			"command/", "ladder/", "client/ladder/", "client/viewer/", "client/space/", "client/food/", "client/ui/",
			"client/craft/", "crafting/display/", "gameplay/", "realism/", "client/realism/");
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

	private static List<String> sources(Path root) throws IOException {
		try (Stream<Path> files = Files.walk(root)) {
			return files.filter(path -> path.toString().endsWith(".java"))
					.map(path -> root.relativize(path).toString().replace('\\', '/')).sorted().toList();
		}
	}

	/** Every main source file of both modules. */
	private static List<String> sources() throws IOException {
		List<String> all = new ArrayList<>(sources(HOST_ROOT));
		all.addAll(sources(RUNTIME_ROOT));
		return all.stream().sorted().toList();
	}

	private static Path file(String relative) {
		Path runtime = RUNTIME_ROOT.resolve(relative);
		return Files.exists(runtime) ? runtime : HOST_ROOT.resolve(relative);
	}

	/** Source without comments, string and char literals (text blocks included). */
	static String code(String relative) throws IOException {
		String source = Files.readString(file(relative));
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
	void everyFileSitsInItsOwnModule() throws IOException {
		List<String> misplaced = new ArrayList<>();
		for (String file : sources(RUNTIME_ROOT)) if (isHost(file)) misplaced.add("runtime has host file " + file);
		for (String file : sources(HOST_ROOT)) if (!isHost(file)) misplaced.add("host has runtime file " + file);
		assertEquals(List.of(), misplaced);
	}

	@Test
	void noResourceShipsInBothJars() throws IOException {
		Set<String> host = resources(HOST_RESOURCES);
		List<String> duplicated = new ArrayList<>();
		for (String path : resources(RUNTIME_RESOURCES)) {
			if (host.contains(path) && !MERGED_RESOURCES.contains(path)) duplicated.add(path);
		}
		assertEquals(List.of(), duplicated);
	}

	@Test
	void eachModListsExactlyItsOwnMixinConfigs() throws IOException {
		for (Path resources : List.of(HOST_RESOURCES, RUNTIME_RESOURCES)) {
			Set<String> listed = new HashSet<>();
			JsonObject mod = JsonParser.parseString(Files.readString(resources.resolve("fabric.mod.json"))).getAsJsonObject();
			for (JsonElement config : mod.getAsJsonArray("mixins")) listed.add(config.getAsString());
			Set<String> present = new HashSet<>();
			try (Stream<Path> configs = Files.list(resources)) {
				configs.filter(path -> path.toString().endsWith(".mixins.json"))
						.forEach(path -> present.add(path.getFileName().toString()));
			}
			assertEquals(present, listed, resources.toString());
			String prefix = resources == RUNTIME_RESOURCES ? "little_chemistry_runtime." : "little_chemistry.";
			for (String config : present) assertTrue(config.startsWith(prefix), config);
		}
	}

	private static Set<String> resources(Path root) throws IOException {
		try (Stream<Path> files = Files.walk(root)) {
			return new HashSet<>(files.filter(Files::isRegularFile)
					.map(path -> root.relativize(path).toString().replace('\\', '/')).toList());
		}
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
		for (Path resources : List.of(HOST_RESOURCES, RUNTIME_RESOURCES)) try (Stream<Path> configs = Files.list(resources)) {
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
			if (CLIENT_IMPORT.matcher(Files.readString(file(file))).find()) violations.add(file);
		}
		assertEquals(List.of(), violations);
	}

	@Test
	void hostAndRuntimeMixinsAreSeparate() throws IOException {
		for (Path resources : List.of(HOST_RESOURCES, RUNTIME_RESOURCES)) {
			try (Stream<Path> configs = Files.list(resources)) {
				for (Path config : configs.filter(path -> path.toString().endsWith(".mixins.json")).toList()) {
					String pkg = JsonParser.parseString(Files.readString(config)).getAsJsonObject().get("package")
							.getAsString().replace("com.yeyito.littlechemistry.", "").replace('.', '/') + "/X.java";
					assertEquals(resources == HOST_RESOURCES, isHost(pkg), config.toString());
				}
			}
		}
	}
}
