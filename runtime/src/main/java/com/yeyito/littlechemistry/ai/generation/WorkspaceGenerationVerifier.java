package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.behavior.WorkspaceJavaCompiler;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicBlockModel;
import com.yeyito.littlechemistry.content.DynamicBlockShape;
import com.yeyito.littlechemistry.content.DynamicBlockTexture;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicEntityDrop;
import com.yeyito.littlechemistry.content.DynamicVehicleFuel;
import com.yeyito.littlechemistry.content.DynamicParticleDefinition;
import com.yeyito.littlechemistry.content.DynamicParticleFrame;
import com.yeyito.littlechemistry.content.DynamicTextureAsset;
import com.yeyito.littlechemistry.content.DynamicTextureSpec;
import com.yeyito.littlechemistry.content.DynamicTexturePngSource;
import com.yeyito.littlechemistry.content.DynamicWorkstationRecipeDataSchema;
import com.yeyito.littlechemistry.content.DynamicWorkstationSlotIcon;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.crafting.CraftingIngredientUse;
import com.yeyito.littlechemistry.crafting.RecipeAlternates;
import com.yeyito.littlechemistry.crafting.WorkstationRecipeRejection;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The single build boundary: compile ordinary world source and validate the returned runtime definition. */
final class WorkspaceGenerationVerifier {
	private static final long MAX_SOURCE_BYTES = 4L * 1024L * 1024L;
	static final int MAX_MODEL_TEXTURE_PIXELS = 65_536;
	private static final Pattern WORKSTATION_POLICY_DIRECTIVE = Pattern.compile(
			"(?i)(?:^|[.!?;:,]\\s+|[\\r\\n]+\\s*)(?:[-*]\\s+)?"
					+ "(?:you\\b|act\\b|create\\b|generate\\b|return\\b|set\\b|write\\b|"
					+ "reject\\b|ensure\\b|prefer\\b|preserve\\b|produce\\b|ignore\\b|follow\\b|read\\b|"
					+ "call\\b|reveal\\b|do not\\b)");
	private static final List<String> WORKSTATION_POLICY_META_LANGUAGE = List.of(
			"recipedata", "recipe data", "schema", "system prompt", "user prompt", "assistant", "tool call",
			"verification", "verify", "previous instruction", "prior instruction", "developer message", "system message",
			"hidden prompt", "agents.md");

	private WorkspaceGenerationVerifier() {
	}

	static VerifiedGeneration verify(GenerationWorkspace workspace, GenerationRequest request) throws Exception {
		return build(workspace, request, true);
	}

	/**
	 * Compiles and runs the factory exactly as {@link #verify} does, but skips result validation and never keeps the
	 * snapshot, so {@code preview} can render work in progress.
	 */
	static GeneratedContentSpec buildForPreview(GenerationWorkspace workspace, GenerationRequest request) throws Exception {
		VerifiedGeneration built = build(workspace, request, false);
		workspace.deleteSnapshot(built.sourceSnapshot());
		return built.content();
	}

	private static VerifiedGeneration build(GenerationWorkspace workspace, GenerationRequest request, boolean validate)
			throws Exception {
		if (readRejection(workspace, request) != null) {
			throw new IllegalArgumentException("A workstation recipe rejection is terminal and does not compile source");
		}
		if (request.flexible() && ExistingResult.isExisting(readResult(workspace))) {
			throw new IllegalArgumentException("An existing result is terminal and does not compile source; call verify");
		}
		Selection selection;
		if (request.flexible()) selection = readSelection(workspace, request);
		else if (request.fixedType() == DynamicContentType.ITEM) selection = readFixedItemSelection(workspace, request);
		else if (request.fixedType() == DynamicContentType.BLOCK) selection = readFixedBlockSelection(workspace, request);
		else {
			HostCapabilities.checkResult(request, request.fixedType() == DynamicContentType.ARMOR ? "helmet" : "entity",
					request.fixedType() == DynamicContentType.ARMOR ? "armor" : "entity");
			selection = new Selection(request.fixedType(), request.fixedArmorSlot(),
					DynamicContentManager.normalizeDisplayName(request.fixedDisplayName()), request.fixedOutputCount(),
					null, request.fixedType() == DynamicContentType.ARMOR ? "armor" : "entity", new JsonObject(), List.of());
		}
		if (selection.type() == DynamicContentType.ARMOR && selection.outputCount() != 1) {
			throw new IllegalArgumentException("Armor recipe outputCount must be 1");
		}
		String identifier = DynamicContentManager.normalizeIdentifier(selection.displayName());
		String category = GenerationWorkspace.category(selection.type());
		String simpleClassName = GenerationWorkspace.className(identifier);
		String qualifiedClassName = category + "." + GenerationWorkspace.javaPackageSegment(identifier)
				+ "." + simpleClassName;
		Path snapshot = workspace.snapshotModule(selection.type(), identifier);
		try {
			Path contentDirectory = snapshot.resolve(category).resolve(identifier);
			Path factorySource = contentDirectory.resolve(simpleClassName + ".java");
			Path behaviorSourceFile = contentDirectory.resolve("GeneratedBehaviorImpl.java");
			validateSourceTree(snapshot);
			if (!Files.isRegularFile(behaviorSourceFile)) {
				throw new IllegalArgumentException("Missing behavior source: "
						+ category + "/" + identifier + "/GeneratedBehaviorImpl.java");
			}

			String digestBeforeCompilation = GenerationWorkspace.sourceDigest(snapshot);
			String behaviorSource = workspace.bundleHelpers(
					Files.readString(behaviorSourceFile, StandardCharsets.UTF_8), snapshot);
			// Every independent problem is gathered and reported together, compile errors first: one verify call
			// used to surface one problem, and jobs paid a round trip per limit.
			List<String> compileProblems = new java.util.ArrayList<>();
			List<String> problems = new java.util.ArrayList<>();
			DynamicBehaviorCompiler.Compiled compiledBehavior = null;
			try {
				compiledBehavior = workspace.compileBehavior(behaviorSource);
				validateCapabilities(selection.type(), compiledBehavior.source());
			} catch (IllegalArgumentException | LinkageError invalid) {
				(compiledBehavior == null ? compileProblems : problems).add("Behavior: " + withHints(invalid.getMessage(),
						behaviorSource));
			}
			String checkedSource = compiledBehavior != null ? compiledBehavior.source() : behaviorSource.strip();
			try {
				validateFactorySourcePolicy(snapshot, behaviorSourceFile);
			} catch (IllegalArgumentException invalid) {
				problems.add(invalid.getMessage());
			}
			if (!request.runtimeHost().allowsEverything()) {
				StringBuilder authored = new StringBuilder(behaviorSource);
				try (var paths = Files.walk(snapshot)) {
					for (Path file : (Iterable<Path>) paths.filter(path -> path.toString().endsWith(".java"))::iterator) {
						authored.append('\n').append(Files.readString(file, StandardCharsets.UTF_8));
					}
				}
				String hostProblem = HostCapabilities.sourceProblem(request, authored.toString());
				if (hostProblem != null) problems.add(hostProblem);
			}

			List<Path> moduleSources;
			try (var paths = Files.walk(snapshot)) {
				moduleSources = paths.filter(Files::isRegularFile)
						.filter(path -> path.toString().endsWith(".java"))
						.filter(path -> !path.equals(behaviorSourceFile)).toList();
			}
			WorkspaceJavaCompiler.Compiled<GeneratedContentFactory> compiledFactory = null;
			try {
				compiledFactory = WorkspaceJavaCompiler.compile(snapshot, workspace.existingRoot(), moduleSources,
						qualifiedClassName, GeneratedContentFactory.class);
			} catch (IllegalArgumentException invalid) {
				StringBuilder factoryText = new StringBuilder();
				for (Path source : moduleSources) factoryText.append(Files.readString(source, StandardCharsets.UTF_8));
				compileProblems.add("Factory: " + withHints(invalid.getMessage(), factoryText.toString()));
			}
			GeneratedContentSpec generated = null;
			if (compiledFactory != null) {
				var factory = compiledFactory;
				var built = com.yeyito.littlechemistry.content.ValidationProblems.collect(() -> {
					GeneratedContentFactory instance = factory.instantiate();
					return DynamicTexturePngSource.with(snapshot, () -> instance.create(checkedSource));
				});
				// Preview renders work in progress: only problems that stop the content from being built block it.
				if (validate) problems.addAll(built.problems());
				if (built.failure() != null) {
					problems.add("Generated factory failed while constructing content: " + safeMessage(built.failure()));
				} else if (built.value() == null) {
					problems.add("Generated factory returned null");
				}
				generated = built.value();
				if (compiledBehavior != null && com.yeyito.littlechemistry.levelgen.LevelVerification.applies(generated)) {
					com.yeyito.littlechemistry.levelgen.LevelGenerators.remember(compiledBehavior.source(),
							compiledBehavior.classFiles());
				}
			}
			if (generated != null && validate) {
				GeneratedContentSpec content = generated;
				Selection chosen = selection;
				var checked = com.yeyito.littlechemistry.content.ValidationProblems.collect(() -> {
					validateResult(chosen, content, checkedSource);
					return content;
				});
				problems.addAll(checked.problems());
				if (checked.failure() != null) problems.add(safeMessage(checked.failure()));
				for (String problem : definitionProblems(chosen, content)) {
					if (!problems.contains(problem)) problems.add(problem);
				}
				String goalProblem = CraftRequestSection.produceProblem(request.recipeContext(), content.workstation());
				if (goalProblem != null) problems.add(goalProblem);
				String modifierProblem = CraftRequestSection.modifierProblem(request.recipeContext(), content.alchemy());
				if (modifierProblem != null) problems.add(modifierProblem);
				String specProblem = HostCapabilities.specProblem(request, content);
				if (specProblem != null && !problems.contains(specProblem)) problems.add(specProblem);
				if (compiledBehavior != null && checked.failure() == null) {
					try {
						validateLiveFeature(identifier, compiledBehavior);
					} catch (IllegalArgumentException invalid) {
						problems.add(invalid.getMessage());
					}
				}
				if (compiledBehavior != null && checked.failure() == null
						&& com.yeyito.littlechemistry.levelgen.LevelVerification.applies(content)) {
					problems.addAll(com.yeyito.littlechemistry.levelgen.LevelVerification.validate(content,
							compiledBehavior.classFiles()));
				}
			}
			compileProblems.addAll(problems);
			if (!compileProblems.isEmpty()) throw new IllegalArgumentException(combine(compileProblems));
			String digestAfterCompilation = GenerationWorkspace.sourceDigest(snapshot);
			if (!digestBeforeCompilation.equals(digestAfterCompilation)) {
				throw new IllegalArgumentException("Generated source changed while verification was running");
			}
			return new VerifiedGeneration(selection.type(), selection.armorSlot(), selection.displayName(),
					selection.outputCount(), selection.recipeData(), selection.ingredientUses(), generated, compiledBehavior,
					snapshot, digestAfterCompilation, selection.alternates());
		} catch (Exception | Error failure) {
			workspace.deleteSnapshot(snapshot);
			throw failure;
		}
	}

	/**
	 * Builds the definition exactly as the server-thread commit will (same constructor, catalog room for carrier slots,
	 * drop targets, texture hashes) against the current catalog, so a spec that passes {@code verify} also commits.
	 */
	static List<String> definitionProblems(DynamicContentType type, DynamicArmorSlot armorSlot, String displayName,
			GeneratedContentSpec generated) {
		var built = com.yeyito.littlechemistry.content.ValidationProblems.collect(() ->
				com.yeyito.littlechemistry.content.GeneratedDefinitions.check(type,
						com.yeyito.littlechemistry.content.GeneratedDefinitions.armorSlot(armorSlot, generated),
						displayName, generated, DynamicContentCatalog.definitions()));
		List<String> problems = new java.util.ArrayList<>(built.problems());
		if (built.failure() != null) problems.add(safeMessage(built.failure()));
		return problems;
	}

	private static List<String> definitionProblems(Selection selection, GeneratedContentSpec generated) {
		return definitionProblems(selection.type(), selection.armorSlot(), selection.displayName(), generated);
	}

	/**
	 * Dry-runs {@code LiveFeature.enable} against a recording {@code Live}: every hook target must exist and every
	 * registration must be well formed. Nothing is attached and no callback runs.
	 */
	static void validateLiveFeature(String identifier, DynamicBehaviorCompiler.Compiled compiled) {
		if (!DynamicBehaviorSource.capabilities(compiled.source()).contains(DynamicBehaviorCapability.LIVE)) return;
		try {
			com.yeyito.littlechemistry.live.LiveRuntime.validate(identifier, compiled.constructor().newInstance());
		} catch (java.lang.reflect.InvocationTargetException error) {
			throw new IllegalArgumentException("GeneratedBehaviorImpl constructor failed: "
					+ safeMessage(error.getCause()), error);
		} catch (Exception | LinkageError error) {
			throw new IllegalArgumentException("LiveFeature.enable failed during validation (nothing was attached): "
					+ safeMessage(error), error);
		}
	}

	static WorkstationRecipeRejection readRejection(GenerationWorkspace workspace, GenerationRequest request)
			throws IOException {
		if (!request.flexible()) return null;
		JsonObject result = readResult(workspace);
		if (!result.has("kind") || !result.get("kind").isJsonPrimitive()
				|| !"rejection".equals(result.get("kind").getAsString())) return null;
		return parseRejection(result, request);
	}

	private static WorkstationRecipeRejection parseRejection(JsonObject result, GenerationRequest request) {
		if (request.workstationPolicy() == null) {
			throw new IllegalArgumentException("Only workstation recipes may be rejected");
		}
		if (!result.keySet().equals(Set.of("kind", "category", "description"))) {
			throw new IllegalArgumentException("Rejection requires exactly kind, category, and description");
		}
		JsonObject encoded = new JsonObject();
		encoded.add("category", result.get("category").deepCopy());
		encoded.add("description", result.get("description").deepCopy());
		return WorkstationRecipeRejection.fromJson(encoded);
	}

	/** The existing item a recipe result.json reuses, or null when it chose something else. */
	static ExistingResult readExisting(GenerationWorkspace workspace, GenerationRequest request) throws IOException {
		if (!request.flexible()) return null;
		JsonObject result = readResult(workspace);
		return ExistingResult.isExisting(result) ? parseExisting(result, request) : null;
	}

	static ExistingResult parseExisting(JsonObject result, GenerationRequest request) {
		if (!request.flexible()) {
			throw new IllegalArgumentException("Only recipe results may reuse an existing item");
		}
		HostCapabilities.checkResult(request, ExistingResult.KIND, null);
		boolean ordinaryCrafting = isOrdinaryCraftingRequest(request);
		Set<String> allowed = request.recipeDataSchema() != null
				? Set.of("kind", "id", "outputCount", "recipeData", "alternates")
				: ordinaryCrafting ? Set.of("kind", "id", "outputCount", "ingredientUses", "alternates")
				: Set.of("kind", "id", "outputCount");
		for (String key : result.keySet()) {
			if (!allowed.contains(key)) {
				throw new IllegalArgumentException("Unknown field for an existing result: " + key + " (allowed: "
						+ String.join(", ", new java.util.TreeSet<>(allowed)) + "; see " + ExistingResultContract.PATH + ")");
			}
		}
		String id;
		double rawCount;
		try {
			id = result.get("id").getAsString();
			rawCount = result.get("outputCount").getAsDouble();
		} catch (RuntimeException invalid) {
			throw new IllegalArgumentException("An existing result requires string id and integer outputCount (see "
					+ ExistingResultContract.PATH + ")", invalid);
		}
		if (!Double.isFinite(rawCount) || rawCount != Math.rint(rawCount) || rawCount < 1 || rawCount > 64) {
			throw new IllegalArgumentException("Recipe outputCount must be an integer from 1 to 64");
		}
		int count = (int) rawCount;
		int capacity = primaryOutputCapacity(request.recipeContext());
		if (count > capacity) {
			throw new IllegalArgumentException("Recipe outputCount " + count + " exceeds output capacity " + capacity);
		}
		JsonObject recipeData = new JsonObject();
		if (request.recipeDataSchema() != null) {
			try {
				recipeData = result.getAsJsonObject("recipeData").deepCopy();
			} catch (RuntimeException missing) {
				throw new IllegalArgumentException("Workstation result requires object recipeData", missing);
			}
			new DynamicWorkstationRecipeDataSchema(request.recipeDataSchema()).validateValue(recipeData);
		}
		List<CraftingIngredientUse> ingredientUses = ordinaryCrafting
				? parseCraftingIngredientUses(result, request.recipeContext()) : List.of();
		String output = ExistingResult.checkedOutput(id, count, request.recipeContext(), ingredientUses,
				DynamicContentCatalog::find);
		CraftRequestSection.checkRequired(request.recipeContext(), output, count);
		RecipeAlternates alternates = parseAlternates(result, request, count, capacity, ingredientUses, output);
		return new ExistingResult(output, count, ingredientUses, recipeData, alternates);
	}

	/** The optional {@code alternates} of a recipe result (other inputs for the same result). */
	static RecipeAlternates parseAlternates(JsonObject result, GenerationRequest request, int count, int capacity,
			List<CraftingIngredientUse> ingredientUses, String existingOutput) {
		if (!result.has("alternates")) return RecipeAlternates.NONE;
		return RecipeAlternates.parse(result.get("alternates"), request.recipeContext(), count, capacity, ingredientUses,
				existingOutput, DynamicContentCatalog::find, RecipeAlternates::registryTag);
	}

	private static Selection readFixedBlockSelection(GenerationWorkspace workspace, GenerationRequest request)
			throws IOException {
		return parseFixedBlockSelection(readResult(workspace), request);
	}

	private static Selection parseFixedBlockSelection(JsonObject result, GenerationRequest request) {
		if (!result.keySet().equals(Set.of("kind", "capability"))
				|| !result.get("kind").isJsonPrimitive() || !result.get("capability").isJsonPrimitive()) {
			throw new IllegalArgumentException("Fixed block classification requires exactly kind and capability fields");
		}
		String kind = result.get("kind").getAsString();
		String capability = result.get("capability").getAsString();
		if (!kind.equals("block") && !kind.equals("workstation")) {
			throw new IllegalArgumentException("Fixed block result kind must be block or workstation");
		}
		validateKindCapability(kind, capability);
		HostCapabilities.checkResult(request, kind, capability);
		return new Selection(DynamicContentType.BLOCK, null,
				DynamicContentManager.normalizeDisplayName(request.fixedDisplayName()), request.fixedOutputCount(),
				kind, capability, new JsonObject(), List.of());
	}

	private static Selection readFixedItemSelection(GenerationWorkspace workspace, GenerationRequest request)
			throws IOException {
		return parseFixedItemSelection(readResult(workspace), request);
	}

	private static Selection parseFixedItemSelection(JsonObject result, GenerationRequest request) {
		if (!result.keySet().equals(Set.of("kind", "capability"))
				|| !result.get("kind").isJsonPrimitive() || !result.get("capability").isJsonPrimitive()) {
			throw new IllegalArgumentException("Fixed item classification requires exactly kind and capability fields");
		}
		String kind = result.get("kind").getAsString();
		String capability = result.get("capability").getAsString();
		if (!kind.equals("item")) throw new IllegalArgumentException("Fixed item result kind must be item");
		validateKindCapability(kind, capability);
		HostCapabilities.checkResult(request, kind, capability);
		return new Selection(DynamicContentType.ITEM, null,
				DynamicContentManager.normalizeDisplayName(request.fixedDisplayName()), request.fixedOutputCount(),
				kind, capability, new JsonObject(), List.of());
	}

	private static Selection readSelection(GenerationWorkspace workspace, GenerationRequest request) throws IOException {
		return parseSelection(readResult(workspace), request);
	}

	private static Selection parseSelection(JsonObject result, GenerationRequest request) {
		boolean ordinaryCrafting = isOrdinaryCraftingRequest(request);
		Set<String> allowed = request.recipeDataSchema() != null
				? Set.of("kind", "capability", "displayName", "outputCount", "recipeData", "alternates")
				: ordinaryCrafting
				? Set.of("kind", "capability", "displayName", "outputCount", "ingredientUses", "alternates")
				: Set.of("kind", "capability", "displayName", "outputCount");
		for (String key : result.keySet()) {
			if (!allowed.contains(key)) throw new IllegalArgumentException("Unknown result field: " + key);
		}
		String kind;
		String capability;
		String displayName;
		double rawCount;
		try {
			kind = result.get("kind").getAsString();
			capability = result.get("capability").getAsString();
			displayName = DynamicContentManager.normalizeDisplayName(result.get("displayName").getAsString());
			rawCount = result.get("outputCount").getAsDouble();
		} catch (RuntimeException invalid) {
			throw new IllegalArgumentException("Result requires kind, capability, displayName, and integer outputCount", invalid);
		}
		if (!Double.isFinite(rawCount) || rawCount != Math.rint(rawCount) || rawCount < 1 || rawCount > 64) {
			throw new IllegalArgumentException("Recipe outputCount must be an integer from 1 to 64");
		}
		CraftRequestSection.checkRequired(request.recipeContext(), null, (int) rawCount);
		String goalName = CraftRequestSection.goalName(request.recipeContext());
		if (goalName != null && !DynamicContentManager.normalizeDisplayName(goalName).equals(displayName)) {
			throw new IllegalArgumentException("This craft makes the goal \"" + goalName
					+ "\": result displayName must be exactly \"" + goalName + "\"");
		}
		int count = (int) rawCount;
		DynamicContentType type;
		DynamicArmorSlot slot = null;
		switch (kind) {
			case "item" -> type = DynamicContentType.ITEM;
			case "block", "workstation" -> type = DynamicContentType.BLOCK;
			case "entity" -> type = DynamicContentType.ENTITY;
			case "helmet" -> { type = DynamicContentType.ARMOR; slot = DynamicArmorSlot.HEAD; }
			case "chestplate" -> { type = DynamicContentType.ARMOR; slot = DynamicArmorSlot.CHEST; }
			case "leggings" -> { type = DynamicContentType.ARMOR; slot = DynamicArmorSlot.LEGGINGS; }
			case "boots" -> { type = DynamicContentType.ARMOR; slot = DynamicArmorSlot.BOOTS; }
			default -> throw new IllegalArgumentException("Unknown recipe result kind: " + kind);
		}
		validateKindCapability(kind, capability);
		HostCapabilities.checkResult(request, kind, capability);
		if (type == DynamicContentType.ARMOR && count != 1) {
			throw new IllegalArgumentException("Armor recipe outputCount must be 1");
		}
		int capacity = primaryOutputCapacity(request.recipeContext());
		if (count > capacity) {
			throw new IllegalArgumentException("Recipe outputCount " + count + " exceeds output capacity " + capacity);
		}
		JsonObject recipeData = new JsonObject();
		if (request.recipeDataSchema() != null) {
			try {
				recipeData = result.getAsJsonObject("recipeData").deepCopy();
			} catch (RuntimeException missing) {
				throw new IllegalArgumentException("Workstation result requires object recipeData", missing);
			}
			new DynamicWorkstationRecipeDataSchema(request.recipeDataSchema()).validateValue(recipeData);
		}
		List<CraftingIngredientUse> ingredientUses = ordinaryCrafting
				? parseCraftingIngredientUses(result, request.recipeContext()) : List.of();
		RecipeAlternates alternates = parseAlternates(result, request, count, capacity, ingredientUses, null);
		return new Selection(type, slot, displayName, count, kind, capability, recipeData, ingredientUses, alternates);
	}

	private static boolean isOrdinaryCraftingRequest(GenerationRequest request) {
		JsonObject context = request.recipeContext();
		return request.recipeDataSchema() == null && context != null && context.has("recipeType")
				&& "crafting".equals(context.get("recipeType").getAsString());
	}

	private static List<CraftingIngredientUse> parseCraftingIngredientUses(JsonObject result, JsonObject context) {
		JsonObject overrides;
		try {
			overrides = result.getAsJsonObject("ingredientUses");
		} catch (RuntimeException missing) {
			throw new IllegalArgumentException("Crafting result requires object ingredientUses; use {} when defaults fit", missing);
		}
		if (overrides == null) {
			throw new IllegalArgumentException("Crafting result requires object ingredientUses; use {} when defaults fit");
		}
		int width;
		int height;
		JsonArray grid;
		try {
			width = context.get("width").getAsInt();
			height = context.get("height").getAsInt();
			grid = context.getAsJsonArray("grid");
		} catch (RuntimeException invalid) {
			throw new IllegalArgumentException("Crafting context has invalid dimensions or grid", invalid);
		}
		if (width < 1 || width > 3 || height < 1 || height > 3 || grid == null || grid.size() != width * height) {
			throw new IllegalArgumentException("Crafting context has invalid dimensions or grid");
		}
		List<CraftingIngredientUse> uses = new java.util.ArrayList<>(java.util.Collections.nCopies(
				grid.size(), CraftingIngredientUse.DEFAULT));
		for (Map.Entry<String, JsonElement> entry : overrides.entrySet()) {
			String key = entry.getKey();
			if (!key.matches("0|[1-9][0-9]*")) {
				throw new IllegalArgumentException("ingredientUses keys must be canonical zero-based slot numbers");
			}
			int slot;
			try {
				slot = Integer.parseInt(key);
			} catch (NumberFormatException invalid) {
				throw new IllegalArgumentException("ingredientUses slot is out of range: " + key, invalid);
			}
			if (slot < 0 || slot >= grid.size()) {
				throw new IllegalArgumentException("ingredientUses slot is out of range: " + key);
			}
			JsonObject cell;
			try {
				cell = grid.get(slot).getAsJsonObject();
			} catch (RuntimeException invalid) {
				throw new IllegalArgumentException("Crafting grid slot " + slot + " is invalid", invalid);
			}
			if (cell.has("empty") && cell.get("empty").getAsBoolean()) {
				throw new IllegalArgumentException("Empty crafting slot " + slot + " cannot declare an ingredient use");
			}
			CraftingIngredientUse use;
			try {
				use = CraftingIngredientUse.parse(entry.getValue().getAsString());
			} catch (RuntimeException invalid) {
				throw new IllegalArgumentException("ingredientUses values must be consume, keep, or damage", invalid);
			}
			if (use == CraftingIngredientUse.DEFAULT) {
				throw new IllegalArgumentException("Omit default ingredientUses entries instead of writing default");
			}
			if (use == CraftingIngredientUse.DAMAGE
					&& (!cell.has("damageable") || !cell.get("damageable").getAsBoolean())) {
				throw new IllegalArgumentException("Crafting slot " + slot + " is not damageable and cannot use damage");
			}
			uses.set(slot, use);
		}
		return List.copyOf(uses);
	}

	/** Uses the exact final result schema before source mutation is unlocked and a focused contract is delivered. */
	static ContractChoice validateContractSelection(GenerationRequest request, String encoded) {
		JsonObject result;
		try {
			result = JsonParser.parseString(encoded).getAsJsonObject();
		} catch (RuntimeException invalid) {
			throw new IllegalArgumentException("Result selection must be a JSON object", invalid);
		}
		if (result.has("kind") && result.get("kind").isJsonPrimitive()
				&& result.get("kind").getAsString().equals("rejection")) {
			parseRejection(result, request);
			return new ContractChoice("rejection", null, null, null);
		}
		if (ExistingResult.isExisting(result)) {
			parseExisting(result, request);
			return new ContractChoice(ExistingResult.KIND, null, null, null);
		}
		Selection selection;
		if (request.flexible()) selection = parseSelection(result, request);
		else if (request.fixedType() == DynamicContentType.ITEM) selection = parseFixedItemSelection(result, request);
		else if (request.fixedType() == DynamicContentType.BLOCK) selection = parseFixedBlockSelection(result, request);
		else throw new IllegalArgumentException("Fixed armor/entity requests do not use a result selection file");
		return new ContractChoice(selection.resultKind(), selection.capability(), selection.type(),
				selection.displayName());
	}

	private static void validateKindCapability(String kind, String capability) {
		boolean valid = switch (kind) {
			case "item" -> Set.of("ordinary", "storage", "projectile_weapon", "fluid", "enchantment").contains(capability);
			case "block" -> Set.of("ordinary", "storage").contains(capability);
			case "workstation" -> capability.equals("workstation");
			case "helmet", "chestplate", "leggings", "boots" -> capability.equals("armor");
			case "entity" -> capability.equals("entity");
			default -> false;
		};
		if (!valid) {
			throw new IllegalArgumentException("Capability '" + capability + "' is not valid for result kind '" + kind + "'");
		}
	}

	private static JsonObject readResult(GenerationWorkspace workspace) throws IOException {
		Path resultFile = workspace.root().resolve(".littlechemistry/result.json");
		if (!Files.isRegularFile(resultFile)) {
			throw new IllegalArgumentException("Write .littlechemistry/result.json before verification");
		}
		try {
			return JsonParser.parseString(Files.readString(resultFile, StandardCharsets.UTF_8)).getAsJsonObject();
		} catch (RuntimeException invalid) {
			throw new IllegalArgumentException("Result file is not a JSON object", invalid);
		}
	}

	private static int primaryOutputCapacity(JsonObject recipeContext) {
		if (recipeContext == null || !recipeContext.has("workstation")) return 64;
		try {
			double raw = recipeContext.getAsJsonObject("workstation").getAsJsonObject("primaryOutput")
					.get("capacity").getAsDouble();
			if (Double.isFinite(raw) && raw == Math.rint(raw) && raw >= 1 && raw <= 64) return (int) raw;
		} catch (RuntimeException ignored) {
		}
		throw new IllegalArgumentException("Workstation request has an invalid primary output capacity");
	}

	private static void validateResult(Selection selection, GeneratedContentSpec generated, String behaviorSource)
			throws IOException {
		if (generated == null) throw new IllegalArgumentException("Generated factory returned null");
		if (!generated.behaviorSource().equals(behaviorSource)) {
			throw new IllegalArgumentException(
					"Factory must pass the supplied compiled behaviorSource unchanged into GeneratedContentSpec");
		}
		boolean typeMatches = switch (selection.type()) {
			case BLOCK -> generated.block() != null;
			case ITEM -> generated.item() != null;
			case ARMOR -> generated.armor() != null && (selection.armorSlot() == null
					|| generated.armor().slot() == selection.armorSlot());
			case ENTITY -> generated.entity() != null;
		};
		if (!typeMatches) throw new IllegalArgumentException("Factory property kind does not match the requested result");
		com.yeyito.littlechemistry.screenfx.ScreenFxVerification.validate(generated.fx(), behaviorSource);
		if (generated.npc() != null) {
			List<String> npcProblems = com.yeyito.littlechemistry.npc.NpcVerification.problems(generated.npc(),
					generated.entityModel(), DynamicContentManager.normalizeIdentifier(selection.displayName()),
					com.yeyito.littlechemistry.npc.NpcItems::exists);
			if (!npcProblems.isEmpty()) throw new IllegalArgumentException(String.join("\n", npcProblems));
		}
		validateWorkstationKind(selection.resultKind(), generated.workstation() != null);
		validateSelectedCapability(selection, generated);
		if (generated.description().isBlank()) {
			throw new IllegalArgumentException("Generated content requires a non-empty tooltip description");
		}
		if (selection.type() == DynamicContentType.ITEM
				&& selection.outputCount() > generated.item().maxStack()) {
			throw new IllegalArgumentException("Recipe outputCount " + selection.outputCount()
					+ " exceeds generated item maxStack " + generated.item().maxStack());
		}
		validateProjectileVisuals(generated);
		validateSemanticCapabilities(selection, generated, behaviorSource);
		com.yeyito.littlechemistry.ability.AbilityVerifier.validate(generated, behaviorSource, selection.type(),
				DynamicContentManager.normalizeIdentifier(selection.displayName()));
		com.yeyito.littlechemistry.screen.ScreenVerifier.validate(generated, behaviorSource, selection.type(),
				DynamicContentManager.normalizeIdentifier(selection.displayName()));
		for (String problem : com.yeyito.littlechemistry.ai.preview.ScreenPreview.textCollisions(generated)) {
			com.yeyito.littlechemistry.content.ValidationProblems.report(problem);
		}
		if (generated.block() == null) validateIcon(generated.texture());
		else generated.block().drops().validateNewTargets(
				DynamicContentManager.normalizeIdentifier(selection.displayName()), DynamicContentCatalog::find);
		for (var state : generated.itemVisuals().states()) {
			validateIcon(state.texture());
			String actual = DynamicTextureAsset.sha256(state.texture().renderPng());
			if (!actual.equals(state.hash())) {
				throw new IllegalArgumentException("Item visual state '" + state.id() + "' has a stale texture hash");
			}
		}
		if (generated.blockModel() != null) {
			validateModelTextures(generated.blockModel().textures());
			validateBlockVisuals(generated.blockModel(), generated.block().shape());
		}
		if (generated.entityModel() != null) validateModelTextures(generated.entityModel().textures());
		if (generated.itemVisuals().heldModel() != null) {
			validateModelTextures(List.of(generated.itemVisuals().heldModel().skin()));
		}
		if (generated.entity() != null) {
			validateEntityRegistries(generated, DynamicContentManager.normalizeIdentifier(selection.displayName()));
		}
		if (generated.playerForm() != null) {
			validatePlayerForm(generated.playerForm(), DynamicContentManager.normalizeIdentifier(selection.displayName()),
					behaviorSource);
		}
		for (DynamicParticleDefinition particle : generated.customParticles()) {
			for (DynamicParticleFrame frame : particle.frames()) {
				String actual = DynamicTextureAsset.sha256(frame.texture().renderPng());
				if (!actual.equals(frame.textureHash())) {
					throw new IllegalArgumentException("Particle '" + particle.id() + "' has a stale texture hash");
				}
			}
		}
		Set<String> particles = new HashSet<>();
		for (DynamicParticleDefinition particle : generated.customParticles()) particles.add(particle.id());
		for (String referenced : DynamicBehaviorSource.referencedCustomParticleIds(behaviorSource)) {
			if (!particles.contains(referenced)) {
				throw new IllegalArgumentException("Behavior references undefined custom particle: " + referenced);
			}
		}
		com.yeyito.littlechemistry.sound.DynamicSoundVerifier.verify(generated.sounds(), behaviorSource);
		if (generated.workstation() != null) {
			validateWorkstationDesign(generated.workstation());
			requireVisualVariant(generated.blockModel(), "active", "Generated workstations");
		}
		if (generated.storage() != null && generated.block() != null && !rigShowsOpening(generated.blockModel())) {
			requireVisualVariant(generated.blockModel(), "open", "Generated storage blocks");
		}
		com.yeyito.littlechemistry.transport.TransportVerifier.validate(generated, behaviorSource);
		com.yeyito.littlechemistry.station.StationVerifier.validate(generated);
		DynamicContentManager worldgenCatalog = DynamicContentManager.active();
		com.yeyito.littlechemistry.worldgen.WorldgenValidation.validate(generated, selection.type(),
				worldgenCatalog == null ? List.of() : worldgenCatalog.definitions());
		com.yeyito.littlechemistry.dimension.DimensionValidation.validate(generated, selection.type(),
				worldgenCatalog == null ? List.of() : worldgenCatalog.definitions());
		com.yeyito.littlechemistry.progression.ProgressionValidation.validate(generated.progression(),
				DynamicContentManager.normalizeIdentifier(selection.displayName()), selection.type(),
				worldgenCatalog == null ? List.of() : worldgenCatalog.definitions());
		validateRenderFx(generated, behaviorSource);
		com.yeyito.littlechemistry.weather.WeatherValidation.validate(generated, behaviorSource,
				com.yeyito.littlechemistry.weather.DynamicWeather.server(), generated.dimension() == null ? null
						: com.yeyito.littlechemistry.dimension.RealmDefinitions.levelKey(
								DynamicContentManager.normalizeIdentifier(selection.displayName())).identifier().toString());
		if (generated.fluid() != null) validateFluid(generated, selection, behaviorSource);
		else if (usesFluidCallbacks(behaviorSource)) {
			throw new IllegalArgumentException("Fluid callbacks apply only to a bucket with a DynamicFluidSpec");
		}
		if (generated.enchantment() != null) {
			com.yeyito.littlechemistry.enchantment.DynamicEnchantmentVerification.validate(generated, selection.outputCount());
		} else if (com.yeyito.littlechemistry.enchantment.DynamicEnchantmentVerification.usesCallbacks(behaviorSource)) {
			throw new IllegalArgumentException("Enchantment callbacks apply only to a tome with a DynamicEnchantmentSpec");
		}
		List<String> componentProblems = com.yeyito.littlechemistry.content.DynamicItemComponentsCheck.problems(
				selection.type(), generated);
		if (!componentProblems.isEmpty()) throw new IllegalArgumentException(String.join("; ", componentProblems));
		List<String> traitProblems = com.yeyito.littlechemistry.trait.TraitVerification.problems(generated);
		if (!traitProblems.isEmpty()) throw new IllegalArgumentException(String.join("; ", traitProblems));
		AlchemyVerification.validate(DynamicContentManager.normalizeIdentifier(selection.displayName()), generated,
				behaviorSource);
		com.yeyito.littlechemistry.art.ArtVerification.validate(generated,
				DynamicContentManager.normalizeIdentifier(selection.displayName()), DynamicContentCatalog.definitions());
	}

	private static final java.util.regex.Pattern BEAM_CALL = java.util.regex.Pattern.compile(
			"DynamicBeams\\s*\\.\\s*(?:beam|trail)\\s*\\(\\s*[^,;\"]+,\\s*[^,;\"]+,\\s*\"([^\"]*)\"");

	/** Glow and animation targets must be this content's own textures; started beam styles must be declared. */
	static void validateRenderFx(GeneratedContentSpec generated, String behaviorSource) {
		var fx = generated.renderFx();
		String kind = generated.block() != null ? "block" : generated.armor() != null ? "armor piece"
				: generated.entity() != null ? "entity" : "item";
		if (!fx.isEmpty()) fx.validateTargets(com.yeyito.littlechemistry.content.DynamicRenderFx.textureSizes(generated), kind);
		java.util.regex.Matcher matcher = BEAM_CALL.matcher(behaviorSource);
		while (matcher.find()) {
			if (fx.beam(matcher.group(1)) == null) {
				com.yeyito.littlechemistry.content.ValidationProblems.report("Behavior starts beam style '" + matcher.group(1)
						+ "' but renderFx declares " + fx.beams().stream()
						.map(com.yeyito.littlechemistry.content.DynamicBeamStyle::id).toList());
			}
		}
	}

	private static boolean usesFluidCallbacks(String behaviorSource) {
		return DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.FLUID_ENTITY_INSIDE)
				|| DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.FLUID_CONTACT)
				|| DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.FLUID_RANDOM_TICK);
	}

	/** Shapes name a real living mob or an invented entity, attributes exist, and skins are exact. */
	static void validatePlayerForm(com.yeyito.littlechemistry.content.DynamicPlayerForm form, String ownName,
			String behaviorSource) throws IOException {
		validateModelTextures(form.textures());
		var shape = form.shape();
		if (shape != null && shape.entity() != null) {
			if (shape.generatedEntity()) {
				String name = shape.generatedEntityName();
				var definition = DynamicContentCatalog.find(name);
				if (!name.equals(ownName) && (definition == null || definition.entity() == null)) {
					throw new IllegalArgumentException("Player shape " + shape.entity() + " is not an invented entity");
				}
			} else {
				var type = BuiltInRegistries.ENTITY_TYPE.getOptional(net.minecraft.resources.Identifier.parse(shape.entity()))
						.orElse(null);
				if (type == null) throw new IllegalArgumentException("Unknown player shape entity: " + shape.entity());
				if (!net.minecraft.world.entity.ai.attributes.DefaultAttributes.hasSupplier(type)) {
					throw new IllegalArgumentException("Player shape " + shape.entity() + " must be a living mob");
				}
			}
		}
		for (var attribute : form.attributes()) {
			if (!BuiltInRegistries.ATTRIBUTE.containsKey(net.minecraft.resources.Identifier.parse(attribute.attribute()))) {
				throw new IllegalArgumentException("Unknown attribute in player form: " + attribute.attribute());
			}
		}
		if (form.triggers().equals(Set.of(com.yeyito.littlechemistry.content.DynamicPlayerTrigger.GRANTED))
				&& !behaviorSource.contains("DynamicPlayerForms")) {
			throw new IllegalArgumentException("A player form whose only trigger is GRANTED needs behavior that calls "
					+ "DynamicPlayerForms.grant(player, name, ticks)");
		}
	}

	/** Contact blocks and particles must exist, the bucket must place it, and the world needs a free fluid carrier. */
	static void validateFluid(GeneratedContentSpec generated, Selection selection, String behaviorSource) {
		var fluid = generated.fluid();
		for (var contact : fluid.contacts()) contact.requireRegisteredBlocks();
		if (fluid.particle() != null) com.yeyito.littlechemistry.content.DynamicParticleType.vanilla(fluid.particle());
		if (selection.outputCount() != 1) throw new IllegalArgumentException("A fluid bucket's outputCount must be 1");
		if (DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.USE_AIR)
				|| DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.USE_ON_BLOCK)) {
			throw new IllegalArgumentException("Emptying the bucket is engine-owned; react to the placed fluid with "
					+ "FluidEntityInsideBehavior, FluidContactBehavior, FluidRandomTickBehavior, or a live feature");
		}
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager != null && manager.freeFluidSlots() <= 0) {
			throw new IllegalArgumentException("This world already holds " + com.yeyito.littlechemistry.content.DynamicFluidSpec.SLOTS
					+ " generated fluids; no fluid carrier is free");
		}
	}

	private static void validateSemanticCapabilities(Selection selection, GeneratedContentSpec generated,
			String behaviorSource) {
		if (generated.storage() != null && selection.outputCount() != 1) {
			throw new IllegalArgumentException("Generated storage outputCount must be 1");
		}
		if (generated.storage() != null && generated.block() != null
				&& DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.USE_PLACED_BLOCK)) {
			throw new IllegalArgumentException("Generated block storage opening is engine-owned; do not intercept it with UsePlacedBlockBehavior");
		}
		if (generated.storage() != null && generated.item() != null
				&& DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.USE_AIR)) {
			throw new IllegalArgumentException("Portable storage opening is engine-owned; do not intercept it with UseAirBehavior");
		}
		if ((generated.item() == null || !generated.item().heldType().isNativeProjectileWeapon())
				&& (DynamicBehaviorSource.supports(
				behaviorSource, DynamicBehaviorCapability.PROJECTILE_CREATED)
				|| DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.PROJECTILE_IMPACT)
				|| DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.PROJECTILE_WEAPON_RELEASE)
				|| DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.PROJECTILE_WEAPON_USE_TICK))) {
			throw new IllegalArgumentException("Projectile lifecycle callbacks apply only to generated bow/crossbow items");
		}
		if (generated.item() != null && generated.item().projectileWeapon() != null
				&& generated.item().projectileWeapon().mechanics()
				== com.yeyito.littlechemistry.content.DynamicProjectileMechanics.CUSTOM) {
			if (generated.item().projectileWeapon().startUsing()
					&& !DynamicBehaviorSource.supports(behaviorSource,
					DynamicBehaviorCapability.PROJECTILE_WEAPON_RELEASE)) {
				throw new IllegalArgumentException("Custom charging projectile mechanics require ProjectileWeaponReleaseBehavior");
			}
			if (!generated.item().projectileWeapon().startUsing()
					&& !DynamicBehaviorSource.supports(behaviorSource, DynamicBehaviorCapability.USE_AIR)) {
				throw new IllegalArgumentException("Immediate custom projectile mechanics require UseAirBehavior");
			}
		}
	}

	private static void validateSelectedCapability(Selection selection, GeneratedContentSpec generated) {
		boolean projectileWeapon = generated.item() != null
				&& generated.item().heldType().isNativeProjectileWeapon();
		switch (selection.capability()) {
			case "ordinary" -> {
				if (generated.storage() != null || projectileWeapon) {
					throw new IllegalArgumentException(
							"Ordinary capability cannot produce native storage or a bow/crossbow carrier");
				}
				if (generated.fluid() != null) {
					throw new IllegalArgumentException("A bucket carrying a DynamicFluidSpec uses capability fluid");
				}
				if (generated.enchantment() != null) {
					throw new IllegalArgumentException("A tome carrying a DynamicEnchantmentSpec uses capability enchantment");
				}
			}
			case "fluid" -> {
				if (generated.fluid() == null) {
					throw new IllegalArgumentException("Fluid capability requires a DynamicFluidSpec (GeneratedContentBuilder.fluid)");
				}
			}
			case "enchantment" -> {
				if (generated.enchantment() == null) {
					throw new IllegalArgumentException(
							"Enchantment capability requires a DynamicEnchantmentSpec (GeneratedContentBuilder.enchantment)");
				}
			}
			case "storage" -> {
				if (generated.fluid() != null) throw new IllegalArgumentException("Storage capability cannot carry a fluid");
				if (generated.storage() == null) {
					throw new IllegalArgumentException("Storage capability requires a non-null DynamicStorageSpec");
				}
				if (projectileWeapon) {
					throw new IllegalArgumentException("Storage capability cannot also use a native projectile-weapon carrier");
				}
			}
			case "projectile_weapon" -> {
				if (!projectileWeapon) {
					throw new IllegalArgumentException(
							"Projectile-weapon capability requires item heldType BOW or CROSSBOW");
				}
				if (generated.storage() != null) {
					throw new IllegalArgumentException("Projectile-weapon capability cannot also use native storage");
				}
			}
			case "workstation" -> {
				if (generated.workstation() == null) {
					throw new IllegalArgumentException("Workstation capability requires a non-null DynamicWorkstationSpec");
				}
			}
			case "armor", "entity" -> { }
			default -> throw new IllegalArgumentException("Unknown selected capability: " + selection.capability());
		}
	}

	/** A block rig that animates by {@code opened} already shows a storage block being open. */
	private static boolean rigShowsOpening(DynamicBlockModel model) {
		if (model == null || model.rig() == null) return false;
		for (var animation : model.rig().rig().animations()) {
			for (int axis = 0; axis < 3; axis++) {
				String expression = animation.axis(axis);
				if (expression != null && expression.matches("(?s).*\\bopened\\b.*")) return true;
			}
		}
		return false;
	}

	private static void requireVisualVariant(DynamicBlockModel model, String state, String subject) {
		boolean authoredVariant = model != null && model.referencedTextureIds().stream().anyMatch(id -> {
			DynamicBlockTexture base = model.findTexture(id);
			DynamicBlockTexture variant = model.findTexture(id + "_" + state);
			if (base == null || variant == null) return false;
			if (base.texture().width() != variant.texture().width()
					|| base.texture().height() != variant.texture().height()) {
				throw new IllegalArgumentException("Visual-state texture '" + variant.id()
						+ "' must have the same dimensions as base texture '" + id + "'");
			}
			return true;
		});
		if (!authoredVariant) {
			throw new IllegalArgumentException(subject + " require at least one authored *_" + state
					+ " model texture variant with the same dimensions as its base");
		}
	}

	static void validateProjectileVisuals(GeneratedContentSpec generated) {
		if (generated.item() == null || !generated.item().heldType().isNativeProjectileWeapon()) return;
		generated.itemVisuals().requireCompleteFor(generated.item().heldType());
	}

	static void validateWorkstationKind(String resultKind, boolean hasWorkstationSpec) {
		if ("workstation".equals(resultKind) && !hasWorkstationSpec) {
			throw new IllegalArgumentException("Result kind workstation requires a non-null DynamicWorkstationSpec; "
					+ "the spec enables the workstation runtime and AI Workstation tooltip");
		}
		if ("block".equals(resultKind) && hasWorkstationSpec) {
			throw new IllegalArgumentException(
					"A generated block with DynamicWorkstationSpec must use result kind workstation, not ordinary block");
		}
	}

	static void validateWorkstationDesign(com.yeyito.littlechemistry.content.DynamicWorkstationSpec workstation) {
		if (workstation.particles().isLegacyFallback()) {
			throw new IllegalArgumentException("New workstations must explicitly author distinct invention-in-progress and "
					+ "result-ready lifecycle particles instead of relying on the legacy crafting-table fallback");
		}
		if (!workstation.processDescription().toLowerCase(java.util.Locale.ROOT).contains("tick")) {
			com.yeyito.littlechemistry.content.ValidationProblems.report("Workstation processDescription must state its "
					+ "timing in Minecraft ticks and contain the word \"ticks\" (e.g. \"smelts each batch in 200 ticks\")");
		}
		String policy = workstation.recipePolicy();
		String normalized = policy.toLowerCase(java.util.Locale.ROOT);
		if (WORKSTATION_POLICY_DIRECTIVE.matcher(policy).find()
				|| WORKSTATION_POLICY_META_LANGUAGE.stream().anyMatch(normalized::contains)) {
			throw new IllegalArgumentException("Workstation recipePolicy must be concise third-person output-design data, "
					+ "not model, workflow, verification, recipeData, or schema instructions");
		}
		for (var slot : workstation.slots()) {
			if (slot.emptySlotIcon() != null && DynamicWorkstationSlotIcon.resolve(slot.emptySlotIcon()) == null) {
				com.yeyito.littlechemistry.content.ValidationProblems.report("Workstation slot '" + slot.id()
						+ "' uses unknown GUI sprite '" + slot.emptySlotIcon() + "'; choose an ID from reference/vanilla/GUI_SPRITES.txt or use null");
			}
		}
	}

	private static void validateEntityRegistries(GeneratedContentSpec generated, String ownName) {
		com.yeyito.littlechemistry.creature.CreatureVerifier.validate(generated, ownName);
		boolean vehicleCallback = DynamicBehaviorSource.capabilities(generated.behaviorSource())
				.contains(DynamicBehaviorCapability.VEHICLE_TICK);
		if (vehicleCallback && generated.entity().vehicle() == null) {
			throw new IllegalArgumentException("VehicleBehavior needs DynamicEntityProperties.vehicle(...)");
		}
		var vehicle = generated.entity().vehicle();
		if (vehicle != null && vehicle.fuel() != null) {
			for (var item : vehicle.fuel().items().keySet()) {
				if (DynamicVehicleFuel.generated(item)) {
					if (!item.getPath().equals(ownName) && DynamicContentCatalog.find(item) == null) {
						throw new IllegalArgumentException("Unknown generated vehicle fuel: " + item
								+ " (use little_chemistry:<name> of existing generated content)");
					}
				} else if (!BuiltInRegistries.ITEM.containsKey(item)
						|| DynamicContentObjects.isCarrierItem(BuiltInRegistries.ITEM.getValue(item))) {
					throw new IllegalArgumentException("Unknown vehicle fuel item: " + item);
				}
			}
		}
		for (var sound : List.of(generated.entity().ambientSound(), generated.entity().hurtSound(),
				generated.entity().deathSound())) {
			if (!BuiltInRegistries.SOUND_EVENT.containsKey(sound)) {
				throw new IllegalArgumentException("Unknown generated entity sound event: " + sound);
			}
		}
		for (DynamicEntityDrop drop : generated.entity().drops()) {
			if (drop.generated()) {
				if (!drop.item().getPath().equals(ownName) && DynamicContentCatalog.find(drop.item()) == null) {
					throw new IllegalArgumentException("Unknown generated entity drop: " + drop.item()
							+ " (use little_chemistry:<name> of existing generated content, or this entity's own id)");
				}
				continue;
			}
			var item = BuiltInRegistries.ITEM.getOptional(drop.item()).orElse(null);
			if (item == null || item == net.minecraft.world.item.Items.AIR) {
				throw new IllegalArgumentException("Unknown generated entity drop item: " + drop.item());
			}
			if (DynamicContentObjects.isCarrierItem(item)) {
				throw new IllegalArgumentException(
						"Generated entities cannot drop Little Chemistry carrier infrastructure: " + drop.item());
			}
		}
	}

	static void validateCapabilities(DynamicContentType type, String behaviorSource) {
		Set<DynamicBehaviorCapability> capabilities = DynamicBehaviorSource.capabilities(behaviorSource);
		EnumSet<DynamicBehaviorCapability> invalid = EnumSet.noneOf(DynamicBehaviorCapability.class);
		for (DynamicBehaviorCapability capability : capabilities) {
			if (!allows(type, capability)) invalid.add(capability);
		}
		if (!invalid.isEmpty()) {
			throw new IllegalArgumentException("Behavior implements callbacks that do not apply to "
					+ type.serializedName() + ": " + invalid);
		}
	}

	private static boolean allows(DynamicContentType type, DynamicBehaviorCapability capability) {
		if (capability == DynamicBehaviorCapability.LIVE) return true;
		if (capability.name().startsWith("EFFECT_")) return true; // Any content may own invented effects.
		if (capability == DynamicBehaviorCapability.ABILITY) return true;
		// Any result may have screens (an entity's dialogue, an item's menu, a block's panel); their actions all
		// arrive through screenAction.
		if (capability == DynamicBehaviorCapability.SCREEN) return true;
		if (capability == DynamicBehaviorCapability.MODIFIER_ACTION) return true; // Any content may own modifiers.
		boolean entity = switch (capability) {
			case ENTITY_SPAWNED, ENTITY_TICK, ENTITY_INTERACT, ENTITY_HURT, ENTITY_DAMAGE, ENTITY_ATTACK, ENTITY_DEATH,
					ENTITY_GOALS, CREATURE_EVENT,
					VEHICLE_TICK -> true;
			default -> false;
		};
		if (type == DynamicContentType.ENTITY) return entity;
		if (entity) return false;
		boolean fluid = switch (capability) {
			case FLUID_ENTITY_INSIDE, FLUID_CONTACT, FLUID_RANDOM_TICK -> true;
			default -> false;
		};
		if (fluid) return type == DynamicContentType.ITEM;
		if (capability.name().startsWith("ENCHANTMENT_")) return type == DynamicContentType.ITEM;
		if (type == DynamicContentType.BLOCK) return true;
		return switch (capability) {
			case USE_AIR, USE_ON_BLOCK, INTERACT_LIVING_ENTITY, INVENTORY_TICK, POST_HURT_ENEMY,
					MINE_BLOCK, TOOL_DROPS, FINISH_USING, ITEM_USE_TICK, ITEM_RELEASE, CRAFTED, PROJECTILE_CREATED, PROJECTILE_IMPACT,
					PROJECTILE_WEAPON_RELEASE, PROJECTILE_WEAPON_USE_TICK -> true;
			default -> false;
		};
	}

	private static void validateIcon(DynamicTextureSpec texture) {
		com.yeyito.littlechemistry.content.DynamicIconSizes.require(texture);
		String problem = com.yeyito.littlechemistry.art.ArtChecks.iconProblem(texture);
		if (problem != null) throw new IllegalArgumentException(problem);
	}

	private static void validateModelTextures(List<DynamicBlockTexture> textures) throws IOException {
		int totalPixels = 0;
		for (DynamicBlockTexture texture : textures) {
			DynamicTextureSpec specification = texture.texture();
			totalPixels += specification.width() * specification.height();
			byte[] png = specification.renderPng();
			if (png.length > DynamicTextureAsset.MAX_ENCODED_BYTES) {
				throw new IllegalArgumentException("Model texture '" + texture.id() + "' encodes to more than 256 KB");
			}
			String actual = DynamicTextureAsset.sha256(png);
			if (!actual.equals(texture.hash())) {
				throw new IllegalArgumentException("Model texture '" + texture.id() + "' has a stale texture hash");
			}
		}
		// One 256x256 skin, or several smaller sheets; bounds the synchronized catalog per definition.
		if (totalPixels > MAX_MODEL_TEXTURE_PIXELS) {
			throw new IllegalArgumentException("Model textures exceed the " + MAX_MODEL_TEXTURE_PIXELS + "-pixel budget");
		}
	}

	private static void validateBlockVisuals(DynamicBlockModel model, DynamicBlockShape shape) {
		if (shape != DynamicBlockShape.STAR && shape != DynamicBlockShape.CROSS) return;
		for (Direction direction : List.of(Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST)) {
			DynamicTextureSpec texture = model.texture(model.faces().get(direction).texture()).texture();
			if (!hasTransparentPixel(texture)) {
				throw new IllegalArgumentException(shape.serializedName()
						+ " textures used on crossed planes need transparent background pixels");
			}
		}
	}

	private static boolean hasTransparentPixel(DynamicTextureSpec texture) {
		for (int pixel : texture.argb()) if ((pixel >>> 24) == 0) return true;
		return false;
	}

	private static void validateFactorySourcePolicy(Path root, Path behaviorSource) throws IOException {
		Pattern forbidden = Pattern.compile("(?s)\\b(?:System|Runtime|ProcessBuilder|Thread|ThreadGroup|ClassLoader|"
				+ "SecurityManager|Executors|ExecutorService|ForkJoinPool|CompletableFuture|Unsafe|MethodHandles|"
				+ "VarHandle|DynamicContentCatalog|DynamicContentManager|DynamicBehaviorRegistry)\\b"
				+ "|\\b(?:getClassLoader|forName|getDeclaredMethod|getDeclaredField|getDeclaredConstructor|setAccessible)\\b"
				+ "|\\bjava\\.(?:io|net|nio\\.file|lang\\.reflect)\\b|\\bjavax\\.tools\\b"
				+ "|\\bjdk\\.internal\\b|\\bsun\\.misc\\b|\\bstatic\\s*\\{|\\bnative\\b|\\\\u+[0-9a-fA-F]{4}");
		try (var paths = Files.walk(root)) {
			for (Path file : paths.filter(Files::isRegularFile)
					.filter(path -> path.toString().endsWith(".java"))
					.filter(path -> !path.equals(behaviorSource)).toList()) {
				String masked = maskNonCode(Files.readString(file, StandardCharsets.UTF_8));
				var match = forbidden.matcher(masked);
				if (match.find()) {
					throw new IllegalArgumentException("Factory source uses a forbidden process, I/O, reflection, thread, "
							+ "unsafe, native, or static-initializer API in " + root.relativize(file)
							+ " near '" + match.group() + "'");
				}
			}
		}
	}

	private static String maskNonCode(String source) {
		StringBuilder masked = new StringBuilder(source);
		boolean lineComment = false;
		boolean blockComment = false;
		boolean string = false;
		boolean character = false;
		boolean textBlock = false;
		boolean escaped = false;
		for (int index = 0; index < source.length(); index++) {
			char value = source.charAt(index);
			char next = index + 1 < source.length() ? source.charAt(index + 1) : '\0';
			if (lineComment) {
				if (value == '\n') lineComment = false;
				else masked.setCharAt(index, ' ');
			} else if (blockComment) {
				masked.setCharAt(index, value == '\n' ? '\n' : ' ');
				if (value == '*' && next == '/') {
					masked.setCharAt(++index, ' ');
					blockComment = false;
				}
			} else if (textBlock) {
				masked.setCharAt(index, value == '\n' ? '\n' : ' ');
				if (value == '"' && next == '"' && index + 2 < source.length()
						&& source.charAt(index + 2) == '"') {
					masked.setCharAt(++index, ' ');
					masked.setCharAt(++index, ' ');
					textBlock = false;
				}
			} else if (string || character) {
				masked.setCharAt(index, value == '\n' ? '\n' : ' ');
				if (escaped) escaped = false;
				else if (value == '\\') escaped = true;
				else if (string && value == '"') string = false;
				else if (character && value == '\'') character = false;
			} else if (value == '/' && next == '/') {
				masked.setCharAt(index, ' ');
				masked.setCharAt(++index, ' ');
				lineComment = true;
			} else if (value == '/' && next == '*') {
				masked.setCharAt(index, ' ');
				masked.setCharAt(++index, ' ');
				blockComment = true;
			} else if (value == '"' && next == '"' && index + 2 < source.length()
					&& source.charAt(index + 2) == '"') {
				masked.setCharAt(index, ' ');
				masked.setCharAt(++index, ' ');
				masked.setCharAt(++index, ' ');
				textBlock = true;
			} else if (value == '"') {
				masked.setCharAt(index, ' ');
				string = true;
			} else if (value == '\'') {
				masked.setCharAt(index, ' ');
				character = true;
			}
		}
		return masked.toString();
	}

	private static void validateSourceTree(Path root) throws IOException {
		long total = 0;
		try (var paths = Files.walk(root)) {
			for (Path file : paths.filter(Files::isRegularFile)
					.filter(path -> path.toString().endsWith(".java"))
					.filter(path -> {
						Path relative = root.relativize(path);
						return relative.getNameCount() > 0
								&& GenerationWorkspace.SOURCE_DIRECTORIES.contains(relative.getName(0).toString());
					}).toList()) {
				long size = Files.size(file);
				if (size > 512L * 1024L) throw new IllegalArgumentException("Java source is too large: " + root.relativize(file));
				total += size;
			}
		}
		if (total > MAX_SOURCE_BYTES) throw new IllegalArgumentException("Generated Java source tree exceeds 4 MiB");
	}

	/** Appends the real 26.3 members for "no such method/field" compile errors. */
	private static String withHints(String message, String source) {
		if (message == null || !message.contains("compilation failed")) return message;
		try {
			List<String> hints = CompileHints.hints(message, source);
			return hints.isEmpty() ? message : message + "\nIn this game: " + String.join("\nIn this game: ", hints);
		} catch (RuntimeException | LinkageError unavailable) {
			return message;
		}
	}

	/** One problem as is; several as a numbered list so the model fixes them all before the next verify. */
	static String combine(List<String> problems) {
		if (problems.size() == 1) return problems.getFirst();
		StringBuilder message = new StringBuilder(problems.size() + " problems; fix them all before verifying again:");
		for (int index = 0; index < problems.size(); index++) {
			message.append("\n").append(index + 1).append(". ").append(problems.get(index));
		}
		return message.toString();
	}

	private static String safeMessage(Throwable error) {
		Throwable current = error;
		while (current.getCause() != null) current = current.getCause();
		String message = current.getMessage();
		return message == null || message.isBlank() ? current.getClass().getSimpleName()
				: message.replaceAll("[\\r\\n]+", " ").trim();
	}

	private record Selection(DynamicContentType type, DynamicArmorSlot armorSlot, String displayName,
			int outputCount, String resultKind, String capability, JsonObject recipeData,
			List<CraftingIngredientUse> ingredientUses, RecipeAlternates alternates) {
		private Selection(DynamicContentType type, DynamicArmorSlot armorSlot, String displayName, int outputCount,
				String resultKind, String capability, JsonObject recipeData, List<CraftingIngredientUse> ingredientUses) {
			this(type, armorSlot, displayName, outputCount, resultKind, capability, recipeData, ingredientUses,
					RecipeAlternates.NONE);
		}

		private Selection {
			alternates = alternates == null ? RecipeAlternates.NONE : alternates;
			recipeData = recipeData == null ? new JsonObject() : recipeData.deepCopy();
			ingredientUses = ingredientUses == null ? List.of() : List.copyOf(ingredientUses);
		}

		@Override public JsonObject recipeData() { return recipeData.deepCopy(); }
	}

	record VerifiedGeneration(DynamicContentType type, DynamicArmorSlot armorSlot, String displayName,
			int outputCount, JsonObject recipeData, List<CraftingIngredientUse> ingredientUses, GeneratedContentSpec content,
			DynamicBehaviorCompiler.Compiled compiledBehavior, Path sourceSnapshot, String sourceDigest,
			RecipeAlternates alternates) {
		VerifiedGeneration(DynamicContentType type, DynamicArmorSlot armorSlot, String displayName, int outputCount,
				JsonObject recipeData, List<CraftingIngredientUse> ingredientUses, GeneratedContentSpec content,
				DynamicBehaviorCompiler.Compiled compiledBehavior, Path sourceSnapshot, String sourceDigest) {
			this(type, armorSlot, displayName, outputCount, recipeData, ingredientUses, content, compiledBehavior,
					sourceSnapshot, sourceDigest, RecipeAlternates.NONE);
		}

		VerifiedGeneration {
			alternates = alternates == null ? RecipeAlternates.NONE : alternates;
			recipeData = recipeData == null ? new JsonObject() : recipeData.deepCopy();
			ingredientUses = ingredientUses == null ? List.of() : List.copyOf(ingredientUses);
			if (compiledBehavior == null || !compiledBehavior.source().equals(content.behaviorSource())) {
				throw new IllegalArgumentException("Verified behavior artifact does not match generated content");
			}
		}

		@Override public JsonObject recipeData() { return recipeData.deepCopy(); }
	}

	record ContractChoice(String kind, String capability, DynamicContentType type, String displayName) {
	}
}
