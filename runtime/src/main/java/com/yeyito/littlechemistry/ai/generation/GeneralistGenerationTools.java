package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * The Little Chemistry tools a generation conversation calls over the Exocortex app API (contract, class_source,
 * preview, verify, read_texture, read_entity_reference); file and shell work uses the model's built-in tools.
 */
final class GeneralistGenerationTools {
	private static final int MAX_FIND_OUTPUT = 24 * 1024;
	private final GenerationWorkspace workspace;
	private final GenerationRequest request;
	private final String entityReferenceSection;

	GeneralistGenerationTools(GenerationWorkspace workspace, GenerationRequest request) {
		this(workspace, request, "");
	}

	GeneralistGenerationTools(GenerationWorkspace workspace, GenerationRequest request, String entityReferenceSection) {
		this.workspace = workspace;
		this.request = request;
		this.entityReferenceSection = entityReferenceSection == null ? "" : entityReferenceSection;
	}

	/** Tools the mod answers itself over the Exocortex app API; file and shell work uses the model's built-in tools. */
	static JsonArray appToolDefinitions() {
		JsonArray tools = new JsonArray();
		tools.add(com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent.tool("verify",
				"Compile the generated factory and behavior, execute the factory, dry-run any LiveFeature (resolving every "
						+ "hook target without attaching it), and validate all request and runtime requirements. On success the "
						+ "result is staged and your job is complete. Fix every diagnostic and call verify again until it succeeds.",
				objectSchema(new String[0]), 600_000));
		tools.add(com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent.tool("preview",
				"Compile and run the factory like verify (without validating or staging) and render what it builds to "
						+ "PNG sheets under preview/: icon, placed block from four angles and its state variants, entity "
						+ "front/side/back/three-quarter at real size, armor on a player-sized mannequin, particle frames. "
						+ "Read the returned files to see the result.",
				objectSchema(new String[0]), 300_000));
		tools.add(com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent.tool("contract",
				"After writing .littlechemistry/result.json, returns the focused authoring contract for the selected result "
						+ "kind (plus native entity references for entities). Call it once before authoring source.",
				objectSchema(new String[0]), 60_000));
		tools.add(classSourceTool());
		tools.add(com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent.tool("read_texture",
				"Export one installed texture (a reference/vanilla/... path from reference/vanilla/TEXTURES.txt) as a PNG in "
						+ "the workspace, plus an enlarged copy when small, and return their paths to Read. rows=true also "
						+ "returns it as RRGGBBAA palette plus hexadecimal rows.",
				objectSchema(new String[] {"path"}, property("path", stringSchema(1, 1_024)),
						property("rows", booleanSchema())), 60_000));
		tools.add(com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent.tool("read_entity_reference",
				"Pair one installed entity texture with a native model factory and translate its CubeListBuilder cuboids, "
						+ "pivots/rotations, and per-face skin rectangles in the rig format DynamicRigBuilder takes 1:1. "
						+ "The texture is exported as a PNG to Read; rows=true also returns its palette/rows text.",
				objectSchema(new String[] {"texture_path", "model_class", "factory_method"},
						property("texture_path", stringSchema(1, 1_024)),
						property("model_class", stringSchema(1, 512)),
						property("factory_method", stringSchema(1, 128)), property("rows", booleanSchema())), 120_000));
		return tools;
	}

	/** Executes one app tool call from the Exocortex conversation. */
	ToolResult executeApp(String name, JsonObject arguments) {
		try {
			return switch (name) {
				case "contract" -> contract();
				case "class_source" -> new ToolResult(classSource(workspace, arguments), null);
				case "preview" -> preview(arguments);
				case "read_texture" -> readTexture(arguments);
				case "read_entity_reference" -> readEntityReference(arguments);
				case "verify" -> verify(arguments);
				default -> failure("UNKNOWN_TOOL", "Unknown Little Chemistry tool: " + name);
			};
		} catch (Exception error) {
			return name.equals("verify") ? failure("VERIFICATION_FAILED", verificationMessage(error))
					: failure("TOOL_FAILED", safeMessage(error));
		}
	}

	private ToolResult contract() throws IOException {
		Path selection = workspace.root().resolve(".littlechemistry/result.json");
		GenerationContracts.Contract fixed = request.flexible() ? null : GenerationContracts.fixedContract(request);
		// Fixed armor/entity jobs have nothing to select; a result.json written out of habit must not block them.
		if (fixed != null || !Files.isRegularFile(selection) || Files.size(selection) == 0) {
			if (fixed == null) {
				return failure("NO_SELECTION", "Write .littlechemistry/result.json with the selected result first");
			}
			JsonObject output = success();
			output.addProperty("contractPath", fixed.path());
			output.addProperty("contract", HostText.render(fixed.content(), request.runtimeHost()::allowsContract));
			List<String> files = GenerationWorkspace.writeSkeleton(workspace.root(), request.fixedType(),
					com.yeyito.littlechemistry.content.DynamicContentManager.normalizeIdentifier(
							com.yeyito.littlechemistry.content.DynamicContentManager.normalizeDisplayName(
									request.fixedDisplayName())));
			JsonObject paths = new JsonObject();
			paths.addProperty("factory", files.get(0));
			paths.addProperty("behavior", files.get(1));
			output.add("sourceFiles", paths);
			String kind = request.fixedType() == com.yeyito.littlechemistry.content.DynamicContentType.ARMOR
					? "armor" : "entity";
			output.addProperty("signatures", HostText.signatures(ApiDigest.forResult(kind, kind, request.fixedType()),
					request.runtimeHost()::allowsContract));
			addRouting(output, CapabilityMap.requestText(request, null), kind, request.runtimeHost());
			return new ToolResult(output, null);
		}
		String encoded = Files.readString(selection, StandardCharsets.UTF_8);
		GenerationContracts.Contract contract = GenerationContracts.contractForResult(request, encoded);
		if (contract.path().equals("reference/contracts/enchantment.md")) {
			com.yeyito.littlechemistry.enchantment.DynamicEnchantmentReference.export(workspace.root());
		}
		JsonObject output = success();
		output.addProperty("contractPath", contract.path());
		output.addProperty("contract", HostText.render(contract.content(), request.runtimeHost()::allowsContract));
		addSkeleton(output, encoded);
		if (contract.path().equals("reference/contracts/entity.md") && !entityReferenceSection.isBlank()) {
			output.addProperty("entityReferences", entityReferenceSection);
		}
		if (!contract.path().equals("reference/contracts/rejection.md")
				&& !contract.path().equals(ExistingResultContract.PATH)) {
			if (request.runtimeHost().allowsContract("live.md")) {
				output.addProperty("liveContractPath", GenerationContracts.LIVE_CONTRACT_PATH);
			}
			WorkspaceGenerationVerifier.ContractChoice choice =
					WorkspaceGenerationVerifier.validateContractSelection(request, encoded);
			addRouting(output, CapabilityMap.requestText(request, choice.displayName()), choice.kind(), request.runtimeHost());
			output.addProperty("reuseCheck", REUSE_CHECK);
			if (alternatesAllowed()) output.addProperty("alternates", ALTERNATES_HINT);
		}
		return new ToolResult(output, null);
	}

	static final String ALTERNATES_HINT = "Optional: where players would expect other materials to make this same "
			+ "result, the way vanilla tools take any planks or cobblestone, blackstone and cobbled deepslate (other "
			+ "woods, stones or metals, or an equivalent ingredient that does not change what it is), add them to "
			+ "result.json as `alternates` per `" + AlternatesContract.PATH + "`. Leave the field out when the "
			+ "material is part of the result's identity.";

	private boolean alternatesAllowed() {
		JsonObject context = request.recipeContext();
		if (context == null || !context.has("recipeType")) return false;
		String type = context.get("recipeType").getAsString();
		return type.equals("workstation") || type.equals("crafting") && request.recipeDataSchema() == null;
	}

	/** Tells the model how many of its alternates will be cached and which inputs keep the recipe they already have. */
	private void addAlternates(JsonObject output, com.yeyito.littlechemistry.crafting.RecipeAlternates alternates,
			String existingOutput) {
		if (alternates.isEmpty() && alternates.notes().isEmpty()) return;
		com.yeyito.littlechemistry.crafting.WorkstationRecipeService manager =
				com.yeyito.littlechemistry.crafting.WorkstationRecipeService.active();
		JsonObject summary;
		if (manager == null || request.recipeContext() == null) {
			summary = new JsonObject();
			summary.addProperty("kept", alternates.entries().size());
		} else {
			summary = manager.previewAlternates(request.recipeContext(), alternates, existingOutput);
		}
		summary.addProperty("note", "Dropped alternates need no fix; inputs that already make something keep it.");
		output.add("alternates", summary);
	}

	/** Shown with a recipe's chosen contract, at the moment the model commits to inventing something. */
	static final String REUSE_CHECK = "Invent by default. Only when this recipe plainly makes an item that already "
			+ "exists (vanilla, `reference/ITEMS.txt`, or this world's `existing/`), such as a block crafted back into its "
			+ "pieces or bone ground into bone meal, give that item instead: rewrite result.json per `"
			+ ExistingResultContract.PATH + "` and call verify.";

	/** Points the model at the optional contracts its request needs: words in the request, then the kind's usual ones. */
	private static void addRouting(JsonObject output, String requestText, String kind,
			com.yeyito.littlechemistry.host.RuntimeHost host) {
		String routing = CapabilityMap.routing(requestText, switch (kind) {
			case "helmet", "chestplate", "leggings", "boots" -> "armor";
			default -> kind;
		}, host::allowsContract);
		if (routing != null) output.addProperty("optionalContracts", routing);
		output.addProperty("nextStep", "Follow this contract, and read every optional contract in reference/API.md whose "
				+ "use fits the concept" + (routing == null ? "" : " (`optionalContracts` names the likely ones)")
				+ " before writing code." + (host.allowsContract("live.md")
						? " When the concept changes the game beyond its own item/block/entity callbacks, also read "
								+ GenerationContracts.LIVE_CONTRACT_PATH + "." : "")
				+ (host.allowsContract("particles.md") ? " " + GenerationContracts.OPTIONAL_PARTICLES_DIRECTION : ""));
	}

	/** Writes the chosen result's factory and behavior skeleton (if absent) and names their exact paths. */
	private void addSkeleton(JsonObject output, String encodedSelection) throws IOException {
		WorkspaceGenerationVerifier.ContractChoice choice =
				WorkspaceGenerationVerifier.validateContractSelection(request, encodedSelection);
		if (choice.type() == null) return;
		String id = com.yeyito.littlechemistry.content.DynamicContentManager.normalizeIdentifier(choice.displayName());
		if (request.flexible() && nameTaken(id)) {
			// Caught here, before any source exists; verify would only find it after the whole job is authored.
			throw new IllegalArgumentException("\"" + choice.displayName() + "\" (`" + id + "`) already names content in "
					+ "this world (see existing/); choose another displayName in .littlechemistry/result.json and call "
					+ "contract again");
		}
		List<String> files = GenerationWorkspace.writeSkeleton(workspace.root(), choice.type(), id);
		JsonObject paths = new JsonObject();
		paths.addProperty("factory", files.get(0));
		paths.addProperty("behavior", files.get(1));
		output.add("sourceFiles", paths);
		output.addProperty("signatures", HostText.signatures(ApiDigest.forResult(choice.kind(), choice.capability(),
				choice.type()), request.runtimeHost()::allowsContract));
	}

	/** The display name in result.json, or null (fixed jobs, or none chosen yet). */
	private String selectedDisplayName() {
		try {
			Path selection = workspace.root().resolve(".littlechemistry/result.json");
			if (!Files.isRegularFile(selection)) return null;
			JsonElement json = JsonParser.parseString(Files.readString(selection, StandardCharsets.UTF_8));
			return json instanceof JsonObject object && object.get("displayName") instanceof com.google.gson.JsonPrimitive name
					&& name.isString() ? name.getAsString() : null;
		} catch (IOException | RuntimeException unreadable) {
			return null;
		}
	}

	/** Every Java file this job authored (its result and helpers), for capability-use hints. */
	private String authoredSources() {
		StringBuilder sources = new StringBuilder();
		for (String category : List.of("items", "blocks", "armors", "entities", "workstations", "helpers")) {
			Path directory = workspace.root().resolve(category);
			if (!Files.isDirectory(directory)) continue;
			try (var files = Files.walk(directory)) {
				for (Path file : (Iterable<Path>) files.filter(path -> path.toString().endsWith(".java"))::iterator) {
					sources.append(Files.readString(file, StandardCharsets.UTF_8)).append('\n');
				}
			} catch (IOException | java.io.UncheckedIOException unreadable) {
				// A hint is optional; an unreadable file simply drops out of it.
			}
		}
		return sources.toString();
	}

	private boolean nameTaken(String id) {
		if (GenerationWorkspace.identifierTaken(workspace.worldRoot(), id)) return true;
		for (String category : List.of("items", "blocks", "armors", "entities", "workstations")) {
			if (Files.isDirectory(workspace.existingDirectory().resolve(category).resolve(id))) return true;
		}
		return false;
	}

	private ToolResult preview(JsonObject arguments) throws Exception {
		requireOnly(arguments);
		long start = System.nanoTime();
		com.yeyito.littlechemistry.content.GeneratedContentSpec content;
		try {
			content = WorkspaceGenerationVerifier.buildForPreview(workspace, request);
		} catch (Exception error) {
			return failure("PREVIEW_FAILED", verificationMessage(error));
		}
		// What the game will draw: verify and commit repair flickering faces and stretched uvs the same way.
		var repaired = com.yeyito.littlechemistry.content.DynamicBlockModelRepair.repair(content);
		content = repaired.value();
		List<com.yeyito.littlechemistry.ai.preview.ContentPreview.Sheet> sheets =
				com.yeyito.littlechemistry.ai.preview.ContentPreview.write(content, workspace.root().resolve("preview"),
						request.runtimeHost()::allowsContract);
		JsonObject output = success();
		JsonArray files = new JsonArray();
		for (var sheet : sheets) {
			JsonObject file = new JsonObject();
			file.addProperty("path", "preview/" + sheet.file());
			file.addProperty("shows", sheet.shows());
			files.add(file);
		}
		output.add("files", files);
		output.addProperty("renderMs", (System.nanoTime() - start) / 1_000_000);
		String cubeNext = addCube(output, content, repaired.report());
		output.addProperty("next", sheets.isEmpty() ? "The factory built nothing visual to preview."
				: "Read each file to see it; fix what looks wrong, then preview again or verify."
						+ (cubeNext == null ? "" : " " + cubeNext));
		String sources = authoredSources();
		// Word hints read the result's name only: descriptions mention storms, gears, and power in passing.
		java.util.function.Predicate<String> offered = request.runtimeHost()::allowsContract;
		String unused = CapabilityMap.unusedHint(CapabilityMap.resultText(request, selectedDisplayName(), null), sources,
				offered);
		String fits = CapabilityMap.contentHint(content,
				CapabilityMap.resultText(request, selectedDisplayName(), content.description()), sources, offered);
		if (unused != null || fits != null) {
			output.addProperty("optionalContracts", unused == null ? fits : fits == null ? unused : unused + " " + fits);
		}
		return new ToolResult(output, null);
	}

	/**
	 * The model repair notes and, when the host has the cube tool, its checks of what the result draws: the content is
	 * written to preview/cube as a resource pack ({@code reference/contracts/cube.md}).
	 */
	private String addCube(JsonObject output, com.yeyito.littlechemistry.content.GeneratedContentSpec content,
			com.yeyito.littlechemistry.content.DynamicBlockModelRepair.Report repairs) {
		if (repairs.changed()) {
			JsonObject fixed = new JsonObject();
			fixed.addProperty("flickeringFaces", repairs.zFightPairs());
			fixed.addProperty("stretchedFaces", repairs.stretchedFaces());
			fixed.add("changes", stringArray(repairs.notes().subList(0, Math.min(20, repairs.notes().size()))));
			fixed.addProperty("note", "Fixed automatically in what the game draws (preview shows it); your source is "
					+ "unchanged. Element numbers count your model's elements from 0.");
			output.add("modelRepairs", fixed);
		}
		if (!request.runtimeHost().allowsContract("cube.md")) return null;
		String name = selectedDisplayName();
		if (name == null && !request.flexible()) name = request.fixedDisplayName();
		String id = name == null ? "result" : com.yeyito.littlechemistry.content.DynamicContentManager.normalizeIdentifier(
				com.yeyito.littlechemistry.content.DynamicContentManager.normalizeDisplayName(name));
		Path project = workspace.root().resolve("preview/cube");
		JsonObject cube = new JsonObject();
		String next = null;
		try {
			var written = com.yeyito.littlechemistry.ai.preview.CubeProject.write(content, id, name == null ? id : name,
					project);
			if (written.isEmpty()) return null;
			cube.addProperty("project", "preview/cube");
			cube.add("blocks", stringArray(written.blocks()));
			if (!written.items().isEmpty()) cube.add("items", stringArray(written.items()));
			if (!written.scenes().isEmpty()) cube.add("assemblyScenes", stringArray(written.scenes()));
			Path binary = com.yeyito.littlechemistry.ai.preview.CubeCheck.binary();
			if (binary == null) {
				cube.addProperty("checks", "cube is not installed on this host; the project is still there to read");
			} else {
				var findings = com.yeyito.littlechemistry.ai.preview.CubeCheck.run(binary, project);
				cube.addProperty("command", binary + " run --project preview/cube ...");
				cube.addProperty("check", findings.check());
				if (!findings.problems().isEmpty()) cube.add("problems", stringArray(findings.problems()));
				cube.addProperty("lint", findings.lint());
				if (!findings.lintFlags().isEmpty()) cube.add("lintFlags", stringArray(findings.lintFlags()));
				long offScale = findings.lintFlags().stream().filter(flag -> flag.contains("px/block")).count();
				if (!findings.problems().isEmpty() || offScale > 0) {
					next = "cube found " + (findings.problems().isEmpty() ? "" : findings.problems().size()
							+ " problem(s) (cube.problems: fix each)" + (offScale > 0 ? " and " : ""))
							+ (offScale > 0 ? offScale + " element(s) whose faces are off vanilla's 16 texture pixels per "
							+ "block (cube.lintFlags: give each face a uv region of its own size, or keep it only if it "
							+ "is a deliberate miniature)" : "") + "; " + CubeContract.PATH + ".";
				}
			}
			cube.addProperty("guide", CubeContract.PATH);
		} catch (IOException | RuntimeException error) {
			cube.addProperty("error", safeMessage(error));
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			cube.addProperty("error", "interrupted");
		}
		output.add("cube", cube);
		return next;
	}

	static JsonObject classSourceTool() {
		return com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent.tool("class_source",
				"Decompile one runtime class (Minecraft, Fabric, Little Chemistry, or a library) into "
						+ "reference/classes/<package path>.java and return that path. `class` is a binary name "
						+ "(net.minecraft.world.entity.LivingEntity) or a simple name (LivingEntity, FluidTags) looked up in "
						+ "reference/classes/INDEX.txt. Optional `find` (Java regex) also returns the matching lines with "
						+ "line numbers, each followed by `context` more lines (default 0), e.g. find \"void jumpFromGround|"
						+ "getJumpPower\" with context 8.",
				objectSchema(new String[] {"class"}, property("class", stringSchema(1, 512)),
						property("find", stringSchema(1, 1_024)), property("context", integerSchema(0, 80))),
				120_000);
	}

	/** The class_source tool, shared with the repair agent. */
	static JsonObject classSource(GenerationWorkspace workspace, JsonObject arguments) throws IOException {
		requireOnly(arguments, "class", "find", "context");
		String requested = requiredString(arguments, "class").strip();
		if (!requested.matches("[A-Za-z_$][A-Za-z0-9_$.]{0,510}")) {
			throw new IllegalArgumentException("class must be a Java class name such as net.minecraft.world.item.Item or Item");
		}
		Pattern find = null;
		if (arguments.has("find")) {
			try {
				find = Pattern.compile(requiredString(arguments, "find"));
			} catch (PatternSyntaxException invalid) {
				throw new IllegalArgumentException("find is not a valid Java regular expression: " + invalid.getDescription());
			}
		}
		int context = optionalInt(arguments, "context", 0, 0, 80);
		JsonObject output = success();
		String className = requested;
		if (!requested.contains(".")) {
			List<String> named = classesNamed(workspace, requested);
			if (named.isEmpty()) {
				throw new IllegalArgumentException("No runtime class is named " + requested + " in reference/classes/INDEX.txt");
			}
			className = named.getFirst();
			if (named.size() > 1) output.add("alsoNamed", stringArray(named.subList(1, Math.min(named.size(), 9))));
		}
		String outer = className.contains("$") ? className.substring(0, className.indexOf('$')) : className;
		String relative = "reference/classes/" + outer.replace('.', '/') + ".java";
		try {
			workspace.materializeReference(relative);
		} catch (IOException unknown) {
			// Reported below with where the class lives now, when it exists elsewhere.
		}
		Path path = workspace.resolve(relative);
		if (!Files.isRegularFile(path)) {
			// Usually a class 26.3 moved (FluidTags, MagmaCube): name where it lives now.
			String simple = className.substring(Math.max(className.lastIndexOf('.'), className.lastIndexOf('$')) + 1);
			List<String> elsewhere = classesNamed(workspace, simple);
			throw new IllegalArgumentException("No runtime class named " + className + (elsewhere.isEmpty() ? ""
					: "; " + simple + " is " + String.join(", ", elsewhere.subList(0, Math.min(elsewhere.size(), 8)))));
		}
		List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
		output.addProperty("class", className);
		output.addProperty("path", relative);
		output.addProperty("lines", lines.size());
		if (find == null) {
			output.addProperty("next", "Read or Grep " + relative + ", or call again with find");
			return output;
		}
		StringBuilder found = new StringBuilder();
		int matches = 0;
		int shownThrough = -1;
		for (int index = 0; index < lines.size(); index++) {
			if (!find.matcher(lines.get(index)).find()) continue;
			matches++;
			if (index <= shownThrough || found.length() >= MAX_FIND_OUTPUT) continue;
			if (shownThrough >= 0 && index > shownThrough + 1) found.append("--\n");
			int end = Math.min(lines.size() - 1, index + context);
			for (int line = index; line <= end; line++) found.append(line + 1).append(": ").append(lines.get(line)).append('\n');
			shownThrough = end;
		}
		output.addProperty("matches", matches);
		output.addProperty("found", found.length() <= MAX_FIND_OUTPUT ? found.toString()
				: found.substring(0, MAX_FIND_OUTPUT) + "\n…truncated; narrow find or Read " + relative);
		return output;
	}

	/**
	 * Binary names in INDEX.txt whose simple name (or nested {@code Outer$Inner} suffix) is {@code simpleName}: the game
	 * first, then Little Chemistry, Fabric, and libraries.
	 */
	private static List<String> classesNamed(GenerationWorkspace workspace, String simpleName) throws IOException {
		Path index = workspace.resolve("reference/classes/INDEX.txt");
		if (!Files.isRegularFile(index)) return List.of();
		List<String[]> found = new ArrayList<>();
		for (String line : Files.readAllLines(index, StandardCharsets.UTF_8)) {
			int tab = line.indexOf('\t');
			if (tab < 0) continue;
			String binary = line.substring(tab + 1).strip();
			if (binary.endsWith("." + simpleName) || binary.endsWith("$" + simpleName)) {
				found.add(new String[] {line.substring(0, tab), binary});
			}
		}
		found.sort(Comparator.<String[]>comparingInt(entry -> switch (entry[0]) {
			case "minecraft", "client" -> 0;
			case "little_chemistry" -> 1;
			default -> entry[0].startsWith("fabric") ? 2 : 3;
		}).thenComparingInt(entry -> entry[1].contains("$") ? 1 : 0).thenComparing(entry -> entry[1]));
		return found.stream().map(entry -> entry[1]).toList();
	}

	private static JsonArray stringArray(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}

	private ToolResult readTexture(JsonObject arguments) throws IOException {
		requireOnly(arguments, "path", "rows");
		String relative = requiredString(arguments, "path");
		if (relative.endsWith(".png")) relative = relative.substring(0, relative.length() - 4) + ".json";
		String canonical = canonicalTextureReference(relative);
		String nested = canonical.substring("reference/vanilla/".length());
		java.awt.image.BufferedImage image = MinecraftReferenceExporter.image(nested);
		String base = canonical.substring(0, canonical.length() - ".json".length());
		String view = ReferencePngs.write(workspace.root(), base, image.getWidth(), image.getHeight(),
				ReferencePngs.argb(image));
		JsonObject output = success();
		output.addProperty("png", base + ".png");
		output.addProperty("view", view);
		output.addProperty("width", image.getWidth());
		output.addProperty("height", image.getHeight());
		output.addProperty("next", "Read " + view + " to see it.");
		if (arguments.has("rows") && arguments.get("rows").getAsBoolean()) {
			workspace.materializeReference(canonical);
			JsonObject texture = JsonParser.parseString(Files.readString(workspace.resolve(canonical),
					StandardCharsets.UTF_8)).getAsJsonObject();
			validateIndexedTextureReference(texture);
			output.add("indexed", texture);
		}
		return new ToolResult(output, null);
	}

	private ToolResult readEntityReference(JsonObject arguments) throws IOException {
		requireOnly(arguments, "texture_path", "model_class", "factory_method", "rows");
		String texturePath = canonicalTextureReference(requiredString(arguments, "texture_path"));
		String modelClass = requiredString(arguments, "model_class");
		String factoryMethod = requiredString(arguments, "factory_method");
		if (!modelClass.matches("[A-Za-z_$][A-Za-z0-9_$.]{0,510}")) {
			throw new IllegalArgumentException("model_class must be a fully qualified Java class name");
		}
		if (!factoryMethod.matches("[A-Za-z_$][A-Za-z0-9_$]{0,127}")) {
			throw new IllegalArgumentException("factory_method must be a Java method name");
		}
		String modelSourcePath = "reference/classes/" + modelClass.replace('.', '/') + ".java";
		workspace.materializeReference(texturePath);
		workspace.materializeReference(modelSourcePath);
		Path sourcePath = workspace.resolve(modelSourcePath);
		if (!Files.isRegularFile(sourcePath)) {
			throw new IllegalArgumentException("Native model class is not available in reference/classes: " + modelClass);
		}
		JsonObject texture = JsonParser.parseString(Files.readString(
				workspace.resolve(texturePath), StandardCharsets.UTF_8)).getAsJsonObject();
		validateIndexedTextureReference(texture);
		JsonObject output = success();
		output.addProperty("texturePath", texturePath);
		java.awt.image.BufferedImage image = MinecraftReferenceExporter.image(
				texturePath.substring("reference/vanilla/".length()));
		String base = texturePath.substring(0, texturePath.length() - ".json".length());
		output.addProperty("texturePng", ReferencePngs.write(workspace.root(), base, image.getWidth(), image.getHeight(),
				ReferencePngs.argb(image)));
		if (arguments.has("rows") && arguments.get("rows").getAsBoolean()) output.add("texture", texture.deepCopy());
		output.add("nativeModel", NativeEntityModelReference.translate(modelClass, factoryMethod,
				Files.readString(sourcePath, StandardCharsets.UTF_8), texture));
		output.addProperty("representation", "native entity reference: cuboids, pivots, rotations, and per-face "
				+ "pixel/normalized UV rectangles on the texture in texturePng");
		output.addProperty("authoringFreedom", "Use this as faithful source material. Generated content may preserve, "
				+ "simplify, extend, or replace the native geometry and texture rather than being forced to clone it.");
		return new ToolResult(output, null);
	}

	private static void validateIndexedTextureReference(JsonObject texture) {
		if (texture.has("tiles")) {
			if (!(texture.get("tiles") instanceof JsonArray tiles) || tiles.isEmpty()) {
				throw new IllegalArgumentException("Tiled texture reference is missing tiles");
			}
			for (JsonElement element : tiles) {
				JsonObject tile = element.getAsJsonObject();
				new DynamicTextureSpec(stringList(tile, "palette"), stringList(tile, "rows"));
			}
		} else {
			new DynamicTextureSpec(stringList(texture, "palette"), stringList(texture, "rows"));
		}
	}

	private static Path normalizedWorkspacePath(String relative) {
		if (relative.indexOf('\\') >= 0) {
			throw new IllegalArgumentException("Workspace paths must use forward slashes");
		}
		Path path = Path.of(relative);
		if (path.isAbsolute()) throw new IllegalArgumentException("Path escapes the generation workspace");
		Path normalized = path.normalize();
		if (normalized.startsWith("..")) throw new IllegalArgumentException("Path escapes the generation workspace");
		return normalized;
	}

	private static boolean isVanillaTexturePath(Path path) {
		return path.getNameCount() >= 3
				&& path.getName(0).toString().equals("reference")
				&& path.getName(1).toString().equals("vanilla")
				&& path.toString().endsWith(".json");
	}

	private static String canonicalTextureReference(String relative) {
		Path normalized = normalizedWorkspacePath(relative);
		String canonical = normalized.toString().replace(java.io.File.separatorChar, '/');
		if (!relative.equals(canonical) || !isVanillaTexturePath(normalized)) {
			throw new IllegalArgumentException(
					"read_texture requires a canonical virtual JSON path under reference/vanilla with no '.', '..', or repeated separators");
		}
		return canonical;
	}

	private static List<String> stringList(JsonObject object, String name) {
		if (!(object.get(name) instanceof JsonArray values)) {
			throw new IllegalArgumentException("Texture reference is missing the " + name + " array");
		}
		List<String> strings = new ArrayList<>(values.size());
		for (var value : values) {
			if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
				throw new IllegalArgumentException("Texture reference " + name + " must contain only strings");
			}
			strings.add(value.getAsString());
		}
		return strings;
	}

	private ToolResult verify(JsonObject arguments) throws Exception {
		requireOnly(arguments);
		var rejection = WorkspaceGenerationVerifier.readRejection(workspace, request);
		if (rejection != null) {
			JsonObject output = success();
			output.addProperty("verified", true);
			output.addProperty("kind", "rejection");
			output.addProperty("category", rejection.category().serializedName());
			output.addProperty("description", rejection.description());
			output.addProperty("message", "The workstation recipe rejection was accepted.");
			return new ToolResult(output, null, rejection);
		}
		ExistingResult existing = WorkspaceGenerationVerifier.readExisting(workspace, request);
		if (existing != null) {
			JsonObject output = success();
			output.addProperty("verified", true);
			output.addProperty("kind", ExistingResult.KIND);
			output.addProperty("id", com.yeyito.littlechemistry.crafting.RecipeOutputs.identity(existing.output()));
			output.addProperty("name", com.yeyito.littlechemistry.crafting.RecipeOutputs.prototype(existing.output())
					.getHoverName().getString());
			output.addProperty("outputCount", existing.outputCount());
			output.addProperty("message", "The recipe will give this existing item.");
			addAlternates(output, existing.alternates(), existing.output());
			return new ToolResult(output, null, null, existing);
		}
		WorkspaceGenerationVerifier.VerifiedGeneration verified = WorkspaceGenerationVerifier.verify(workspace, request);
		workspace.stage(verified);
		JsonObject output = success();
		output.addProperty("verified", true);
		output.addProperty("kind", verified.type().serializedName());
		output.addProperty("displayName", verified.displayName());
		output.addProperty("outputCount", verified.outputCount());
		output.addProperty("message", "Compilation and all runtime requirements passed.");
		List<String> identityWarnings = ItemIdentityLint.warnings(
				com.yeyito.littlechemistry.behavior.DynamicBehaviorSource.behaviorPart(verified.content().behaviorSource()));
		if (!identityWarnings.isEmpty()) {
			JsonArray warnings = new JsonArray();
			identityWarnings.forEach(warnings::add);
			output.add("warnings", warnings);
		}
		var workstation = verified.content().workstation();
		if (workstation != null && !workstation.recipesFrom().isEmpty()) {
			JsonArray shares = new JsonArray();
			for (var parent : workstation.recipesFrom()) {
				var parentDefinition = com.yeyito.littlechemistry.content.DynamicContentCatalog.find(parent.workstation());
				if (parentDefinition == null || parentDefinition.workstation() == null) continue;
				JsonObject share = new JsonObject();
				share.addProperty("workstation", parent.workstation());
				JsonObject slots = new JsonObject();
				com.yeyito.littlechemistry.crafting.WorkstationFamilies.slotMap(workstation,
						parentDefinition.workstation(), parent.slots()).forEach(slots::addProperty);
				share.add("slotsToParent", slots);
				shares.add(share);
			}
			output.add("sharesRecipesFrom", shares);
		}
		addAlternates(output, verified.alternates(), null);
		return new ToolResult(output, verified);
	}

	private static ToolResult failure(String code, String message) {
		JsonObject output = new JsonObject();
		output.addProperty("ok", false);
		output.addProperty("code", code);
		output.addProperty("message", message);
		return new ToolResult(output, null);
	}

	private static JsonObject success() {
		JsonObject output = new JsonObject();
		output.addProperty("ok", true);
		return output;
	}

	private static String verificationMessage(Throwable error) {
		Throwable current = error;
		while (current.getCause() != null && current.getCause() != current) current = current.getCause();
		String message = current.getMessage();
		if (message == null || message.isBlank()) message = current.getClass().getSimpleName();
		return message.length() <= 24_000 ? message : message.substring(0, 24_000) + "\n…truncated…";
	}

	private static String safeMessage(Throwable error) {
		Throwable current = error;
		while (current.getCause() != null && current.getCause() != current) current = current.getCause();
		String message = current.getMessage();
		if (message == null || message.isBlank()) message = current.getClass().getSimpleName();
		String normalized = message.replaceAll("[\\r\\n]+", " ").trim();
		return normalized.length() <= 8_000 ? normalized : normalized.substring(0, 8_000) + "…";
	}

	private static void requireOnly(JsonObject arguments, String... allowed) {
		Set<String> names = Set.of(allowed);
		for (String name : arguments.keySet()) {
			if (!names.contains(name)) throw new IllegalArgumentException("Unknown argument: " + name);
		}
	}

	private static String requiredString(JsonObject object, String key) {
		JsonElement value = object.get(key);
		if (value == null || !value.isJsonPrimitive()) throw new IllegalArgumentException("Missing string: " + key);
		return value.getAsString();
	}

	private static int optionalInt(JsonObject object, String key, int fallback, int minimum, int maximum) {
		if (!object.has(key)) return fallback;
		double raw = object.get(key).getAsDouble();
		if (!Double.isFinite(raw) || raw != Math.rint(raw) || raw < minimum || raw > maximum) {
			throw new IllegalArgumentException(key + " must be an integer from " + minimum + " to " + maximum);
		}
		return (int) raw;
	}

	private static JsonObject objectSchema(String[] required, JsonObject... properties) {
		JsonObject schema = new JsonObject();
		schema.addProperty("type", "object");
		JsonObject encodedProperties = new JsonObject();
		for (JsonObject property : properties) {
			String name = property.remove("_name").getAsString();
			encodedProperties.add(name, property);
		}
		schema.add("properties", encodedProperties);
		JsonArray requiredFields = new JsonArray();
		for (String name : required) requiredFields.add(name);
		schema.add("required", requiredFields);
		schema.addProperty("additionalProperties", false);
		return schema;
	}

	private static JsonObject property(String name, JsonObject schema) {
		schema.addProperty("_name", name);
		return schema;
	}

	private static JsonObject stringSchema(int minimum, int maximum) {
		JsonObject schema = new JsonObject();
		schema.addProperty("type", "string");
		schema.addProperty("minLength", minimum);
		schema.addProperty("maxLength", maximum);
		return schema;
	}

	private static JsonObject integerSchema(int minimum, int maximum) {
		JsonObject schema = new JsonObject();
		schema.addProperty("type", "integer");
		schema.addProperty("minimum", minimum);
		schema.addProperty("maximum", maximum);
		return schema;
	}

	private static JsonObject booleanSchema() {
		JsonObject schema = new JsonObject();
		schema.addProperty("type", "boolean");
		return schema;
	}

	/** Tool results are JSON text; images reach the model as PNG files it Reads (read_texture, preview). */
	record ToolResult(JsonObject output, WorkspaceGenerationVerifier.VerifiedGeneration verified,
			com.yeyito.littlechemistry.crafting.WorkstationRecipeRejection rejection, ExistingResult existing) {
		ToolResult(JsonObject output, WorkspaceGenerationVerifier.VerifiedGeneration verified) {
			this(output, verified, null, null);
		}

		ToolResult(JsonObject output, WorkspaceGenerationVerifier.VerifiedGeneration verified,
				com.yeyito.littlechemistry.crafting.WorkstationRecipeRejection rejection) {
			this(output, verified, rejection, null);
		}
	}
}
