package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** Exocortex-style general filesystem/process tools plus one final build verifier. */
final class GeneralistGenerationTools {
	private static final int MAX_TEXT_ARGUMENT = 512 * 1024;
	private static final int MAX_TOOL_OUTPUT = 80 * 1024;
	private static final int MAX_WALK_FILES = 50_000;
	private static final int MAX_FIND_OUTPUT = 24 * 1024;
	private static final Set<String> NAMES = Set.of(
			"bash", "read", "read_texture", "read_entity_reference",
			"grep", "glob", "write", "edit", "patch", "verify");

	private final GenerationWorkspace workspace;
	private final GenerationRequest request;
	private final String entityReferenceSection;
	private String deliveredContractPath;

	GeneralistGenerationTools(GenerationWorkspace workspace, GenerationRequest request) {
		this(workspace, request, "");
	}

	GeneralistGenerationTools(GenerationWorkspace workspace, GenerationRequest request, String entityReferenceSection) {
		this.workspace = workspace;
		this.request = request;
		this.entityReferenceSection = entityReferenceSection == null ? "" : entityReferenceSection;
	}

	static JsonArray definitions() {
		JsonArray tools = new JsonArray();
		tools.add(tool("bash", "Run a bash command in the generation workspace. Use for ordinary source inspection and diagnostics; commands time out and return stdout/stderr.",
				objectSchema(new String[] {"command"}, property("command", stringSchema(1, 32_768)),
						property("timeout_seconds", integerSchema(1, 30)))));
		tools.add(tool("read", "Read a UTF-8 text file with line numbers. Runtime class-source paths under reference/classes are materialized on demand; use read_texture instead for texture JSON.",
				objectSchema(new String[] {"path"}, property("path", stringSchema(1, 1_024)),
						property("offset", integerSchema(1, 1_000_000)), property("limit", integerSchema(1, 2_000)))));
		tools.add(tool("read_texture", "Export one installed texture as a PNG (plus an enlarged copy) to Read; rows=true also returns palette/rows text.",
				objectSchema(new String[] {"path"}, property("path", stringSchema(1, 1_024)), property("rows", booleanSchema()))));
		tools.add(tool("read_entity_reference", "Pair one installed entity texture with a native model factory and list its bones (parent, pivot, rotation) and boxes (texOffs, addBox, mirror, per-face skin rectangles) in the rig format DynamicRigBuilder takes 1:1. The texture is exported as a PNG to Read.",
				objectSchema(new String[] {"texture_path", "model_class", "factory_method"},
						property("texture_path", stringSchema(1, 1_024)),
						property("model_class", stringSchema(1, 512)),
						property("factory_method", stringSchema(1, 128)))));
		tools.add(tool("grep", "Search UTF-8 files recursively with a Java regular expression and optional glob filter.",
				objectSchema(new String[] {"pattern"}, property("pattern", stringSchema(1, 4_096)),
						property("path", stringSchema(0, 1_024)), property("glob", stringSchema(0, 512)),
						property("ignore_case", booleanSchema()), property("limit", integerSchema(1, 2_000)))));
		tools.add(tool("glob", "List workspace files matching a glob such as **/*.java, sorted by path.",
				objectSchema(new String[] {"pattern"}, property("pattern", stringSchema(1, 512)),
						property("path", stringSchema(0, 1_024)), property("limit", integerSchema(1, 5_000)))));
		tools.add(tool("write", "Create or replace a UTF-8 source file inside the writable job workspace.",
				objectSchema(new String[] {"path", "content"}, property("path", stringSchema(1, 1_024)),
						property("content", stringSchema(0, MAX_TEXT_ARGUMENT)))));
		tools.add(tool("edit", "Replace one unique exact text region in a writable file.",
				objectSchema(new String[] {"path", "old_text", "new_text"}, property("path", stringSchema(1, 1_024)),
						property("old_text", stringSchema(1, MAX_TEXT_ARGUMENT)),
						property("new_text", stringSchema(0, MAX_TEXT_ARGUMENT)))));
		tools.add(tool("patch", "Apply a standard unified diff relative to the workspace (patch -p0). Paths must be writable and may not escape the workspace.",
				objectSchema(new String[] {"diff"}, property("diff", stringSchema(1, MAX_TEXT_ARGUMENT)))));
		tools.add(tool("verify", "Compile the generated factory and behavior, execute the factory, and validate all request and runtime requirements. Fix every diagnostic and call verify again until successful.",
				objectSchema(new String[0])));
		return tools;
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
				case "verify", "read_texture", "read_entity_reference" -> execute(name, arguments);
				default -> failure("UNKNOWN_TOOL", "Unknown Little Chemistry tool: " + name);
			};
		} catch (Exception error) {
			return failure("TOOL_FAILED", safeMessage(error));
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
			output.addProperty("contract", fixed.content());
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
			output.addProperty("signatures", ApiDigest.forResult(kind, kind, request.fixedType()));
			return new ToolResult(output, null);
		}
		String encoded = Files.readString(selection, StandardCharsets.UTF_8);
		GenerationContracts.Contract contract = GenerationContracts.contractForResult(request, encoded);
		if (contract.path().equals("reference/contracts/enchantment.md")) {
			com.yeyito.littlechemistry.enchantment.DynamicEnchantmentReference.export(workspace.root());
		}
		JsonObject output = success();
		output.addProperty("contractPath", contract.path());
		output.addProperty("contract", contract.content());
		addSkeleton(output, encoded);
		if (contract.path().equals("reference/contracts/entity.md") && !entityReferenceSection.isBlank()) {
			output.addProperty("entityReferences", entityReferenceSection);
		}
		if (!contract.path().equals("reference/contracts/rejection.md")) {
			output.addProperty("liveContractPath", GenerationContracts.LIVE_CONTRACT_PATH);
			output.addProperty("nextStep", "Follow this contract. When the concept changes the game beyond its own "
					+ "item/block/entity callbacks, also read " + GenerationContracts.LIVE_CONTRACT_PATH + ". "
					+ GenerationContracts.OPTIONAL_PARTICLES_DIRECTION);
		}
		return new ToolResult(output, null);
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
		output.addProperty("signatures", ApiDigest.forResult(choice.kind(), choice.capability(), choice.type()));
	}

	private boolean nameTaken(String id) {
		if (GenerationWorkspace.identifierTaken(workspace.worldRoot(), id)) return true;
		for (String category : List.of("items", "blocks", "armors", "entities", "workstations")) {
			if (Files.isDirectory(workspace.root().resolve("existing").resolve(category).resolve(id))) return true;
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
		List<com.yeyito.littlechemistry.ai.preview.ContentPreview.Sheet> sheets =
				com.yeyito.littlechemistry.ai.preview.ContentPreview.write(content, workspace.root().resolve("preview"));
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
		output.addProperty("next", sheets.isEmpty() ? "The factory built nothing visual to preview."
				: "Read each file to see it; fix what looks wrong, then preview again or verify.");
		return new ToolResult(output, null);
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

	ToolResult execute(String name, JsonObject arguments) {
		if (!NAMES.contains(name)) return failure("UNKNOWN_TOOL", "Unknown generalist tool: " + name);
		try {
			if (arguments.has("_malformed")) throw new IllegalArgumentException("Tool arguments were not valid JSON");
			ToolResult result = switch (name) {
				case "bash" -> bash(arguments);
					case "read" -> read(arguments);
					case "read_texture" -> readTexture(arguments);
					case "read_entity_reference" -> readEntityReference(arguments);
				case "grep" -> grep(arguments);
				case "glob" -> glob(arguments);
				case "write" -> write(arguments);
				case "edit" -> edit(arguments);
				case "patch" -> patch(arguments);
				case "verify" -> verify(arguments);
				default -> throw new AssertionError(name);
			};
			return Set.of("bash", "write", "edit", "patch").contains(name)
					? attachFocusedContract(result) : result;
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
			return failure("INTERRUPTED", "Tool execution was interrupted");
		} catch (Exception error) {
			return failure(name.equals("verify") ? "VERIFICATION_FAILED" : "TOOL_FAILED",
					name.equals("verify") ? verificationMessage(error) : safeMessage(error));
		}
	}

	/**
	 * Selection and implementation context are deliberately staged. Once any mutating tool observes a valid result file,
	 * return exactly that kind's contract once; this also covers a model that creates the file through bash or patch.
	 */
	private ToolResult attachFocusedContract(ToolResult result) throws IOException {
		if (!selectionRequired() || !result.output().has("ok") || !result.output().get("ok").getAsBoolean()) return result;
		Path selection = workspace.root().resolve(".littlechemistry/result.json");
		if (!Files.isRegularFile(selection) || Files.size(selection) == 0
				|| Files.size(selection) > MAX_TEXT_ARGUMENT) return result;
		try {
			GenerationContracts.Contract contract = GenerationContracts.contractForResult(
					request, Files.readString(selection, StandardCharsets.UTF_8));
			if (contract.path().equals(deliveredContractPath)) return result;
			deliveredContractPath = contract.path();
				result.output().addProperty("selectedContractPath", contract.path());
				result.output().addProperty("selectedContract", contract.content());
				addSkeleton(result.output(), Files.readString(selection, StandardCharsets.UTF_8));
				if (contract.path().equals("reference/contracts/entity.md") && !entityReferenceSection.isBlank()) {
					result.output().addProperty("selectedEntityReferences", entityReferenceSection);
				}
			String nextStep = "Follow only the selected contract before authoring source; read reference/API.md and exact class "
					+ "source only as that contract requires.";
			if (!contract.path().equals("reference/contracts/rejection.md")) {
				result.output().addProperty("optionalParticleContractPath", "reference/contracts/particles.md");
				nextStep += " " + GenerationContracts.OPTIONAL_PARTICLES_DIRECTION;
			}
			result.output().addProperty("nextStep", nextStep);
		} catch (IllegalArgumentException invalid) {
			result.output().addProperty("selectionContractError", invalid.getMessage());
		}
		return result;
	}

	private ToolResult bash(JsonObject arguments) throws IOException, InterruptedException {
		requireOnly(arguments, "command", "timeout_seconds");
		String command = requiredString(arguments, "command");
		int timeout = optionalInt(arguments, "timeout_seconds", 20, 1, 30);
		List<String> sandbox = sandboxCommand(List.of("/bin/bash", "-lc", command));
		ProcessBuilder builder = new ProcessBuilder(sandbox)
				.directory(workspace.root().toFile()).redirectErrorStream(false);
		configureSandboxEnvironment(builder);
		Process process = builder.start();
		ByteArrayOutputStream stdout = new ByteArrayOutputStream();
		ByteArrayOutputStream stderr = new ByteArrayOutputStream();
		Thread outReader = Thread.startVirtualThread(() -> copyBounded(process.getInputStream(), stdout));
		Thread errorReader = Thread.startVirtualThread(() -> copyBounded(process.getErrorStream(), stderr));
		boolean completed = process.waitFor(timeout, TimeUnit.SECONDS);
		terminateProcessTree(process);
		if (!completed) process.waitFor(5, TimeUnit.SECONDS);
		outReader.join(Duration.ofSeconds(5));
		errorReader.join(Duration.ofSeconds(5));
		JsonObject output = success();
		output.addProperty("exitCode", completed ? process.exitValue() : -1);
		output.addProperty("timedOut", !completed);
		output.addProperty("stdout", truncate(stdout.toString(StandardCharsets.UTF_8)));
		output.addProperty("stderr", truncate(stderr.toString(StandardCharsets.UTF_8)));
		return new ToolResult(output, null);
	}

	private List<String> sandboxCommand(List<String> command) throws IOException {
		Path bubblewrap = Path.of("/usr/bin/bwrap");
		if (!Files.isExecutable(bubblewrap)) {
			throw new IOException("General process tools require /usr/bin/bwrap so the world job can be isolated from the host");
		}
		boolean awaitingSelection = selectionRequired() && deliveredContractPath == null;
		boolean terminalRejection = "reference/contracts/rejection.md".equals(deliveredContractPath);
		boolean restrictedWorkspace = awaitingSelection || terminalRejection;
		Path selectionFile = workspace.root().resolve(".littlechemistry/result.json");
		if (awaitingSelection) {
			Files.createDirectories(selectionFile.getParent());
			if (!Files.exists(selectionFile)) Files.createFile(selectionFile);
		}
		List<String> sandbox = new ArrayList<>(List.of(
				bubblewrap.toString(), "--die-with-parent", "--unshare-all", "--new-session", "--clearenv",
				"--ro-bind", "/usr", "/usr", "--ro-bind", "/bin", "/bin",
				"--ro-bind", "/lib", "/lib", "--ro-bind", "/etc", "/etc",
				"--proc", "/proc", "--dev", "/dev", "--tmpfs", "/tmp",
				restrictedWorkspace ? "--ro-bind" : "--bind", workspace.root().toString(), "/workspace",
				"--chdir", "/workspace",
				"--setenv", "HOME", "/workspace", "--setenv", "PATH", "/usr/bin:/bin",
				"--setenv", "LANG", "C.UTF-8", "--setenv", "LC_ALL", "C.UTF-8"));
		if (awaitingSelection) {
			// Bind only the control file, never the directory: pre-contract bash cannot stage source payloads beside it.
			sandbox.addAll(List.of("--bind", selectionFile.toString(), "/workspace/.littlechemistry/result.json"));
		}
		if (Files.exists(Path.of("/lib64"))) {
			sandbox.addAll(11, List.of("--ro-bind", "/lib64", "/lib64"));
		}
		for (String readOnly : List.of("existing", "reference", ".existing-sourcepath", "request.json")) {
			Path source = workspace.root().resolve(readOnly);
			if (Files.exists(source)) sandbox.addAll(List.of(
					"--ro-bind", source.toString(), "/workspace/" + readOnly));
		}
		sandbox.addAll(List.of(
				"/usr/bin/prlimit", "--as=805306368", "--fsize=16777216", "--cpu=30", "--nofile=256", "--"));
		sandbox.addAll(command);
		Path systemdRun = Path.of("/usr/bin/systemd-run");
		String runtimeDirectory = System.getenv("XDG_RUNTIME_DIR");
		String busAddress = System.getenv("DBUS_SESSION_BUS_ADDRESS");
		if (!Files.isExecutable(systemdRun) || runtimeDirectory == null || runtimeDirectory.isBlank()
				|| busAddress == null || busAddress.isBlank()) return sandbox;
		List<String> limited = new ArrayList<>(List.of(
				systemdRun.toString(), "--user", "--scope", "--quiet", "--collect",
				"--property=MemoryMax=768M", "--property=MemorySwapMax=0",
				"--property=TasksMax=64", "--property=CPUQuota=200%", "--"));
		limited.addAll(sandbox);
		return limited;
	}

	private static void configureSandboxEnvironment(ProcessBuilder builder) {
		String runtimeDirectory = System.getenv("XDG_RUNTIME_DIR");
		String busAddress = System.getenv("DBUS_SESSION_BUS_ADDRESS");
		builder.environment().clear();
		if (runtimeDirectory != null && !runtimeDirectory.isBlank()) {
			builder.environment().put("XDG_RUNTIME_DIR", runtimeDirectory);
		}
		if (busAddress != null && !busAddress.isBlank()) {
			builder.environment().put("DBUS_SESSION_BUS_ADDRESS", busAddress);
		}
	}

	private ToolResult read(JsonObject arguments) throws IOException {
		requireOnly(arguments, "path", "offset", "limit");
		String relative = requiredString(arguments, "path");
		Path normalized = normalizedWorkspacePath(relative);
		if (isVanillaTexturePath(normalized)) {
			throw new IllegalArgumentException(
					"Use read_texture for texture references so the complete palette/rows representation is returned without line-number decoration");
		}
		workspace.materializeReference(relative);
		Path path = workspace.resolve(relative);
		if (!Files.isRegularFile(path)) throw new IllegalArgumentException("File does not exist: " + relative);
		if (Files.size(path) > 2L * 1024L * 1024L) throw new IllegalArgumentException("File is too large for read: " + relative);
		String text = Files.readString(path, StandardCharsets.UTF_8);
		if (text.indexOf('\0') >= 0) throw new IllegalArgumentException("File is not UTF-8 text: " + relative);
		List<String> lines = text.lines().toList();
		int offset = optionalInt(arguments, "offset", 1, 1, 1_000_000);
		int limit = optionalInt(arguments, "limit", 400, 1, 2_000);
		StringBuilder selected = new StringBuilder();
		int end = Math.min(lines.size(), offset - 1 + limit);
		for (int index = offset - 1; index < end; index++) {
			selected.append(index + 1).append('\t').append(lines.get(index)).append('\n');
			if (selected.length() >= MAX_TOOL_OUTPUT) break;
		}
		JsonObject output = success();
		output.addProperty("path", relative);
		output.addProperty("totalLines", lines.size());
		output.addProperty("content", truncate(selected.toString()));
		return new ToolResult(output, null);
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

	private ToolResult grep(JsonObject arguments) throws IOException {
		requireOnly(arguments, "pattern", "path", "glob", "ignore_case", "limit");
		String expression = requiredString(arguments, "pattern");
		boolean ignoreCase = arguments.has("ignore_case") && arguments.get("ignore_case").getAsBoolean();
		Pattern pattern;
		try {
			pattern = Pattern.compile(expression, ignoreCase ? Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE : 0);
		} catch (PatternSyntaxException invalid) {
			throw new IllegalArgumentException("Invalid grep regular expression: " + invalid.getMessage());
		}
		String relative = optionalString(arguments, "path", "");
		Path start = workspace.resolve(relative);
		if (!Files.exists(start)) throw new IllegalArgumentException("Search path does not exist: " + relative);
		String fileGlob = optionalString(arguments, "glob", "**");
		PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + fileGlob);
		int limit = optionalInt(arguments, "limit", 500, 1, 2_000);
		List<Path> files = files(start);
		StringBuilder matches = new StringBuilder();
		int count = 0;
		for (Path file : files) {
			Path relativeFile = start.equals(file) ? file.getFileName() : start.relativize(file);
			if (!matcher.matches(relativeFile) && !matcher.matches(file.getFileName())) continue;
			if (Files.size(file) > 2L * 1024L * 1024L) continue;
			List<String> lines;
			try {
				lines = Files.readAllLines(file, StandardCharsets.UTF_8);
			} catch (IOException invalidText) {
				continue;
			}
			for (int line = 0; line < lines.size(); line++) {
				if (!pattern.matcher(lines.get(line)).find()) continue;
				matches.append(workspace.root().relativize(file)).append(':').append(line + 1).append(':')
						.append(lines.get(line)).append('\n');
				if (++count >= limit || matches.length() >= MAX_TOOL_OUTPUT) break;
			}
			if (count >= limit || matches.length() >= MAX_TOOL_OUTPUT) break;
		}
		JsonObject output = success();
		output.addProperty("matches", count);
		output.addProperty("content", truncate(matches.toString()));
		return new ToolResult(output, null);
	}

	private ToolResult glob(JsonObject arguments) throws IOException {
		requireOnly(arguments, "pattern", "path", "limit");
		String expression = requiredString(arguments, "pattern");
		String relative = optionalString(arguments, "path", "");
		Path start = workspace.resolve(relative);
		if (!Files.exists(start)) throw new IllegalArgumentException("Glob path does not exist: " + relative);
		PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + expression);
		int limit = optionalInt(arguments, "limit", 1_000, 1, 5_000);
		JsonArray results = new JsonArray();
		for (Path file : files(start)) {
			Path candidate = workspace.root().relativize(file);
			Path fromStart = start.equals(file) ? file.getFileName() : start.relativize(file);
			if (!matcher.matches(candidate) && !matcher.matches(fromStart)) continue;
			results.add(candidate.toString());
			if (results.size() >= limit) break;
		}
		JsonObject output = success();
		output.add("paths", results);
		output.addProperty("limited", results.size() >= limit);
		return new ToolResult(output, null);
	}

	private ToolResult write(JsonObject arguments) throws IOException {
		requireOnly(arguments, "path", "content");
		String relative = requiredString(arguments, "path");
		String content = requiredString(arguments, "content");
		requireSelectionBeforeSourceMutation(relative);
		workspace.requireWritable(relative);
		Path path = workspace.resolve(relative);
		Files.createDirectories(path.getParent());
		Files.writeString(path, content, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
				StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
		JsonObject output = success();
		output.addProperty("path", relative);
		output.addProperty("bytes", content.getBytes(StandardCharsets.UTF_8).length);
		return new ToolResult(output, null);
	}

	private ToolResult edit(JsonObject arguments) throws IOException {
		requireOnly(arguments, "path", "old_text", "new_text");
		String relative = requiredString(arguments, "path");
		requireSelectionBeforeSourceMutation(relative);
		workspace.requireWritable(relative);
		Path path = workspace.resolve(relative);
		String original = Files.readString(path, StandardCharsets.UTF_8);
		String oldText = requiredString(arguments, "old_text");
		int first = original.indexOf(oldText);
		if (first < 0) throw new IllegalArgumentException("old_text was not found exactly");
		if (original.indexOf(oldText, first + oldText.length()) >= 0) {
			throw new IllegalArgumentException("old_text matches more than once; include more context");
		}
		String replacement = requiredString(arguments, "new_text");
		Files.writeString(path, original.substring(0, first) + replacement + original.substring(first + oldText.length()),
				StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING);
		JsonObject output = success();
		output.addProperty("path", relative);
		output.addProperty("replacements", 1);
		return new ToolResult(output, null);
	}

	private ToolResult patch(JsonObject arguments) throws IOException, InterruptedException {
		requireOnly(arguments, "diff");
		String diff = requiredString(arguments, "diff");
		for (String line : diff.lines().toList()) {
			if (!line.startsWith("--- ") && !line.startsWith("+++ ")) continue;
			String path = line.substring(4).split("[\\t ]", 2)[0];
			if (path.equals("/dev/null")) continue;
			while (path.startsWith("a/") || path.startsWith("b/")) path = path.substring(2);
			requireSelectionBeforeSourceMutation(path);
			workspace.requireWritable(path);
			workspace.resolve(path);
		}
		ProcessBuilder builder = new ProcessBuilder(sandboxCommand(
				List.of("/usr/bin/patch", "--batch", "--forward", "-p0")))
				.directory(workspace.root().toFile()).redirectErrorStream(true);
		configureSandboxEnvironment(builder);
		Process process = builder.start();
		process.getOutputStream().write(diff.getBytes(StandardCharsets.UTF_8));
		process.getOutputStream().close();
		boolean completed = process.waitFor(20, TimeUnit.SECONDS);
		if (!completed) terminateProcessTree(process);
		String output = new String(process.getInputStream().readNBytes(MAX_TOOL_OUTPUT), StandardCharsets.UTF_8);
		if (!completed || process.exitValue() != 0) {
			throw new IllegalArgumentException("Patch failed: " + output.strip());
		}
		JsonObject result = success();
		result.addProperty("output", output);
		return new ToolResult(result, null);
	}

	private boolean selectionRequired() {
		return request.flexible() || request.fixedType() == com.yeyito.littlechemistry.content.DynamicContentType.ITEM
				|| request.fixedType() == com.yeyito.littlechemistry.content.DynamicContentType.BLOCK;
	}

	private void requireSelectionBeforeSourceMutation(String relative) {
		if (!selectionRequired()) return;
		Path normalized = normalizedWorkspacePath(relative);
		if ("reference/contracts/rejection.md".equals(deliveredContractPath)) {
			throw new IllegalArgumentException("A workstation recipe rejection is terminal; call verify without changing the "
					+ "selection or authoring source");
		}
		if (deliveredContractPath != null && !deliveredContractPath.equals("reference/contracts/rejection.md")) return;
		if (normalized.equals(Path.of(".littlechemistry/result.json"))) return;
		throw new IllegalArgumentException("Select the result capability in .littlechemistry/result.json and receive its "
				+ "focused contract before modifying source");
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
		WorkspaceGenerationVerifier.VerifiedGeneration verified = WorkspaceGenerationVerifier.verify(workspace, request);
		workspace.stage(verified);
		JsonObject output = success();
		output.addProperty("verified", true);
		output.addProperty("kind", verified.type().serializedName());
		output.addProperty("displayName", verified.displayName());
		output.addProperty("outputCount", verified.outputCount());
		output.addProperty("message", "Compilation and all runtime requirements passed.");
		return new ToolResult(output, verified);
	}

	private static List<Path> files(Path start) throws IOException {
		if (Files.isRegularFile(start, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return List.of(start);
		try (var paths = Files.walk(start)) {
			return paths.filter(path -> Files.isRegularFile(path, java.nio.file.LinkOption.NOFOLLOW_LINKS))
					.limit(MAX_WALK_FILES)
					.sorted(Comparator.comparing(Path::toString)).toList();
		}
	}

	private static void terminateProcessTree(Process process) {
		List<ProcessHandle> descendants = process.toHandle().descendants()
				.sorted(Comparator.comparingLong(ProcessHandle::pid).reversed()).toList();
		for (ProcessHandle descendant : descendants) descendant.destroy();
		for (ProcessHandle descendant : descendants) {
			if (descendant.isAlive()) descendant.destroyForcibly();
		}
		if (process.isAlive()) process.destroy();
		if (process.isAlive()) process.destroyForcibly();
	}

	private static void copyBounded(java.io.InputStream input, ByteArrayOutputStream output) {
		try (input) {
			byte[] buffer = new byte[8_192];
			int read;
			while ((read = input.read(buffer)) >= 0) {
				if (output.size() < MAX_TOOL_OUTPUT) {
					output.write(buffer, 0, Math.min(read, MAX_TOOL_OUTPUT - output.size()));
				}
			}
		} catch (IOException ignored) {
		}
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

	private static String truncate(String value) {
		return value.length() <= MAX_TOOL_OUTPUT ? value : value.substring(0, MAX_TOOL_OUTPUT) + "\n…truncated…";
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

	private static String optionalString(JsonObject object, String key, String fallback) {
		return object.has(key) ? requiredString(object, key) : fallback;
	}

	private static int optionalInt(JsonObject object, String key, int fallback, int minimum, int maximum) {
		if (!object.has(key)) return fallback;
		double raw = object.get(key).getAsDouble();
		if (!Double.isFinite(raw) || raw != Math.rint(raw) || raw < minimum || raw > maximum) {
			throw new IllegalArgumentException(key + " must be an integer from " + minimum + " to " + maximum);
		}
		return (int) raw;
	}

	private static JsonObject tool(String name, String description, JsonObject parameters) {
		JsonObject tool = new JsonObject();
		tool.addProperty("type", "function");
		tool.addProperty("name", name);
		tool.addProperty("description", description);
		tool.add("parameters", parameters);
		tool.addProperty("strict", false);
		return tool;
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
			com.yeyito.littlechemistry.crafting.WorkstationRecipeRejection rejection) {
		ToolResult(JsonObject output, WorkspaceGenerationVerifier.VerifiedGeneration verified) {
			this(output, verified, null);
		}

		JsonElement responseOutput() {
			return new JsonPrimitive(output.toString());
		}

		JsonElement exocortexContent() {
			return new JsonPrimitive(output.toString());
		}
	}
}
