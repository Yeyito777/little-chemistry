package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.live.LiveRuntime;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Repairs generated content the moment it fails at runtime: the error goes back to the Exocortex conversation that
 * invented it (or a new one), the model fixes and verifies {@code GeneratedBehaviorImpl}, and the fixed behavior is
 * published in place for the server and every client.
 */
public final class LiveRepairService {
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/repair");
	/** A repair continues while each fix changes the failure; the same error after this many fixes stops it. */
	private static final int MAX_SAME_FAILURE_FIXES = 3;
	/** Cost ceiling per content, whatever the progress. */
	private static final int MAX_REPAIRS_PER_HOUR = 10;
	private static final long HOUR_MILLIS = 60 * 60_000L;
	/** A fix that held this long counts as having worked; a later failure starts a fresh streak. */
	private static final long HELD_MILLIS = 30 * 60_000L;
	private static final int MAX_FOLLOW_UPS = 3;
	private static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();
	private static final com.google.gson.Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final String SYSTEM_PROMPT = """
			You are Little Chemistry's repair agent inside a live Minecraft 26.3 game. Generated content that another agent
			invented failed at runtime. Your working directory is a repair workspace holding that content's complete
			published source under `<category>/<name>/`, the world's other content under read-only `existing/`, and
			`reference/` (API.md, contracts/, classes/INDEX.txt; decompile any runtime class with `class_source`).
			Fix the cause in `<category>/<name>/GeneratedBehaviorImpl.java`, keeping every promised capability: removing or
			weakening a LiveFeature, hook, or mechanic the content promises is never a fix. Read exact Minecraft source
			instead of guessing. Call `verify` until it succeeds; it compiles the behavior, dry-runs any LiveFeature, and
			publishes the fix live. If the failure is not caused by this source (one machine's broken install or class
			path, another mod, a server fault), call `not_a_source_bug` with the reason instead and change nothing. Then
			end your turn with one short sentence.
			""";
	private static final String FOLLOW_UP = """
			The repair is not finished: `verify` has not succeeded yet. Continue in this workspace and call `verify` \
			until it succeeds.""";

	private static volatile LiveRepairService active;

	private final MinecraftServer server;
	private final Set<String> running = ConcurrentHashMap.newKeySet();
	private final Map<String, History> histories = new ConcurrentHashMap<>();
	private final Map<String, Future<?>> tasks = new ConcurrentHashMap<>();
	/** Journals of running repairs: a stopping server suspends them and the next start carries them on. */
	private final Map<String, GenerationJob> journals = new ConcurrentHashMap<>();
	/** Failure signature -> time a repair agent (or triage) judged it not to be a source bug; not repaired again. */
	private final Map<String, Long> environmentFaults = new ConcurrentHashMap<>();

	private LiveRepairService(MinecraftServer server) {
		this.server = server;
	}

	public static void start(MinecraftServer server) {
		LiveRepairService service = new LiveRepairService(server);
		active = service;
		LiveRuntime.setRepairSink(service::failed);
	}

	public static void stop(MinecraftServer server) {
		LiveRepairService service = active;
		if (service == null || service.server != server) return;
		active = null;
		LiveRuntime.setRepairSink(null);
		service.tasks.forEach((name, task) -> {
			GenerationJob journal = service.journals.get(name);
			if (journal != null) journal.suspend();
			if (journal == null || !journal.suspended()) task.cancel(true);
		});
	}

	/** Carries on a repair an earlier server process journaled (its conversation, or a new one when it is gone). */
	static void resume(MinecraftServer server, GenerationJob journal) {
		LiveRepairService service = active;
		JsonObject request = journal.request();
		String name = request.get("name").getAsString();
		DynamicContentManager manager = DynamicContentManager.active();
		if (service == null || service.server != server || manager == null
				|| manager.findDefinition(Engine.id(name)) == null || !service.running.add(name)) {
			LOGGER.info("Not resuming {} for {}: the content is gone or already being repaired", journal, name);
			journal.finish();
			return;
		}
		Attempt attempt = new Attempt(request.get("number").getAsInt(), request.get("streak").getAsInt(),
				request.get("afterRecentFix").getAsBoolean());
		History history = service.histories.computeIfAbsent(name, ignored -> new History());
		synchronized (history) {
			history.times.addLast(System.currentTimeMillis());
			history.lastSignature = signature(request.get("report").getAsString());
			history.streak = attempt.sameFailureStreak();
		}
		LOGGER.info("Resumed {} for {}", journal, name);
		service.submit(name, request.get("report").getAsString(), attempt, history, journal.adopt());
	}

	/** True while a repair for this content is running (used by tests and status). */
	public static boolean repairing(String name) {
		LiveRepairService service = active;
		return service != null && service.running.contains(name);
	}

	private void failed(String name, String report) {
		if (!server.isRunning()) return;
		String faultKey = name + "|" + signature(report);
		Long judged = environmentFaults.get(faultKey);
		if (judged != null && System.currentTimeMillis() - judged < HOUR_MILLIS) {
			LOGGER.info("{} failed again with a known environment fault; not repairing", name);
			return;
		}
		var verdict = com.yeyito.littlechemistry.live.LiveFailureTriage.classify(report);
		if (verdict == com.yeyito.littlechemistry.live.LiveFailureTriage.Verdict.NO_HOOK_AGENT) {
			// Every hooking feature fails the same way on that game; the player was told when it reported.
			if (environmentFaults.putIfAbsent("|no-hook-agent", System.currentTimeMillis()) == null) {
				LOGGER.warn("A game could not load the live hook agent; not repairing its features:\n{}", report);
			}
			return;
		}
		if (com.yeyito.littlechemistry.live.LiveFailureTriage.isEnvironmentFault(verdict)) {
			environmentFaults.put(faultKey, System.currentTimeMillis());
			LOGGER.warn("{} failed because a game could not compile generated source at all (broken class path); "
					+ "not repairing:\n{}", name, report);
			notifyPlayers(Component.literal(com.yeyito.littlechemistry.host.LcRuntime.prefixText() + name + " could not compile on one game: "
					+ firstLine(report) + ". That game's class path is broken; the content is not being changed.")
					.withStyle(ChatFormatting.YELLOW));
			return;
		}
		if (!running.add(name)) {
			LOGGER.info("{} failed again while its repair is running; the running repair continues", name);
			return;
		}
		History history = histories.computeIfAbsent(name, ignored -> new History());
		long now = System.currentTimeMillis();
		String signature = signature(report);
		Attempt attempt;
		synchronized (history) {
			while (!history.times.isEmpty() && now - history.times.peekFirst() > HOUR_MILLIS) history.times.removeFirst();
			boolean held = history.lastPublished > 0 && now - history.lastPublished > HELD_MILLIS;
			boolean sameAsBefore = !held && signature.equals(history.lastSignature);
			int streak = sameAsBefore ? history.streak + 1 : 1;
			if (sameAsBefore && history.streak >= MAX_SAME_FAILURE_FIXES) {
				running.remove(name);
				if (!history.gaveUpNotified) {
					history.gaveUpNotified = true;
					notifyPlayers(Component.literal(com.yeyito.littlechemistry.host.LcRuntime.prefixText() + name + " still fails the same way after "
							+ MAX_SAME_FAILURE_FIXES + " fixes; leaving it until it fails differently.")
							.withStyle(ChatFormatting.RED));
				}
				return;
			}
			if (history.times.size() >= MAX_REPAIRS_PER_HOUR) {
				running.remove(name);
				if (!history.gaveUpNotified) {
					history.gaveUpNotified = true;
					notifyPlayers(Component.literal(com.yeyito.littlechemistry.host.LcRuntime.prefixText() + name + " has been repaired "
							+ MAX_REPAIRS_PER_HOUR + " times this hour; pausing its repairs.")
							.withStyle(ChatFormatting.RED));
				}
				return;
			}
			history.gaveUpNotified = false;
			history.times.addLast(now);
			history.lastSignature = signature;
			history.streak = streak;
			attempt = new Attempt(history.times.size(), streak, history.lastPublished > 0 && !held);
		}
		submit(name, report, attempt, history, journal(name, report, attempt));
	}

	private GenerationJob journal(String name, String report, Attempt attempt) {
		JsonObject request = new JsonObject();
		request.addProperty("name", name);
		request.addProperty("report", report);
		request.addProperty("number", attempt.number());
		request.addProperty("streak", attempt.sameFailureStreak());
		request.addProperty("afterRecentFix", attempt.afterRecentFix());
		try {
			return GenerationJob.create(GenerationJob.directory(server), "repair", request, null, java.util.List.of());
		} catch (IOException | RuntimeException error) {
			LOGGER.warn("Could not journal the repair of {}; it will not survive a restart", name, error);
			return null;
		}
	}

	private void submit(String name, String report, Attempt attempt, History history, GenerationJob journal) {
		if (journal != null) journals.put(name, journal);
		tasks.put(name, EXECUTOR.submit(() -> {
			try {
				if (repair(name, report, attempt, journal)) {
					synchronized (history) {
						history.lastPublished = System.currentTimeMillis();
					}
				}
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
			} catch (ExocortexAgent.SuspendedException suspended) {
				LOGGER.info("Repair of {} suspended; it continues after the restart", name);
			} catch (Throwable failure) {
				LOGGER.error("Repair of {} failed", name, failure);
				notifyPlayers(Component.literal(com.yeyito.littlechemistry.host.LcRuntime.prefixText() + "Could not repair " + name + ": "
						+ firstLine(failure.getMessage())).withStyle(ChatFormatting.RED));
			} finally {
				if (journal != null) journal.finish();
				journals.remove(name, journal);
				running.remove(name);
				tasks.remove(name);
			}
		}));
	}

	private static final class History {
		final Deque<Long> times = new ArrayDeque<>();
		String lastSignature = "";
		int streak;
		long lastPublished;
		boolean gaveUpNotified;
	}

	/** Which repair this is: number this hour, same-failure streak, and whether a recent fix of ours just failed. */
	private record Attempt(int number, int sameFailureStreak, boolean afterRecentFix) {
	}

	/** The failure's exception line with numbers removed, so the same bug at other coordinates matches. */
	static String signature(String report) {
		return firstLine(report).replaceAll("[0-9]+", "#");
	}

	/** Runs one repair; true when a fix was published. */
	private boolean repair(String name, String report, Attempt attempt, GenerationJob journal) throws Exception {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) return false;
		DynamicContentDefinition definition = manager.findDefinition(Engine.id(name));
		if (definition == null) return false;
		notifyPlayers(Component.literal(com.yeyito.littlechemistry.host.LcRuntime.prefixText()).withStyle(ChatFormatting.AQUA)
				.append(Component.literal(definition.displayName() + " failed (" + firstLine(report) + "). "
						+ ExocortexAgent.MODEL_DISPLAY_NAME + " is repairing it…").withStyle(ChatFormatting.GRAY)));
		Path worldRoot = manager.generationWorkspaceRoot().toAbsolutePath().normalize();
		Path jobs = worldRoot.resolve(".jobs");
		ConversationLedger.Entry entry = ConversationLedger.find(worldRoot, name);
		ExocortexAgent.Checkpoint saved = journal == null ? null : journal.checkpoint();
		GenerationWorkspace reopened = saved != null && journal.workspace() != null
				? GenerationWorkspace.reopen(worldRoot, journal.workspace()) : null;
		if (journal != null && saved != null && reopened == null) {
			ExocortexAgent.abandon(saved, com.yeyito.littlechemistry.host.LcRuntime.hostOrFallback(definition.host())
					.exocortexApp());
			journal.startOver();
		}
		Path jobRoot = reopened != null ? reopened.root() : entry != null && entry.jobRoot().normalize().startsWith(jobs)
				? entry.jobRoot() : jobs.resolve("repair-" + UUID.randomUUID());
		String category = GenerationWorkspace.category(definition.type());
		String behaviorPath = category + "/" + name + "/GeneratedBehaviorImpl.java";
		AtomicReference<DynamicBehaviorCompiler.Compiled> staged = new AtomicReference<>();
		AtomicReference<String> notSourceBug = new AtomicReference<>();
		long opening = System.nanoTime();
		try (GenerationWorkspace workspace = reopened != null ? reopened
				: GenerationWorkspace.openRepair(worldRoot, jobRoot, definition)) {
			if (journal != null && reopened == null) journal.workspace(workspace.root());
			LOGGER.info("Repair workspace for {} ready in {} ms", name, (System.nanoTime() - opening) / 1_000_000);
			ExocortexAgent.ToolExecutor tools = (tool, input) -> switch (tool) {
				case "verify" -> verify(workspace, definition, behaviorPath, staged);
				case "not_a_source_bug" -> notSourceBug(input, notSourceBug);
				case "class_source" -> classSource(workspace, input);
				case "contract" -> ExocortexAgent.ToolOutput.ok(GenerationContracts.liveContract());
				default -> ExocortexAgent.ToolOutput.error("Unknown repair tool: " + tool);
			};
			String prompt = prompt(definition, behaviorPath, report, attempt);
			ExocortexAgent.Result result = null;
			java.util.function.BooleanSupplier done = () -> staged.get() != null || notSourceBug.get() != null;
			try {
				if (reopened != null) {
					try {
						// After a restart: carry on the journaled conversation; once its turn is over, check the
						// restored workspace ourselves before asking the model to verify again.
						result = agent(definition, workspace, tools, journal).continueRun(saved, done, FOLLOW_UP,
								MAX_FOLLOW_UPS, () -> {
									if (!done.getAsBoolean()) {
										try {
											tools.execute("verify", new JsonObject());
										} catch (Exception ignored) {
											// The follow-up asks the model to repair and verify.
										}
									}
								});
					} catch (ExocortexAgent.ConversationGoneException gone) {
						LOGGER.info("Journaled repair conversation for {} is gone; repairing in a new one", name);
						journal.startOver();
					}
				}
				if (result == null && entry != null && jobRoot.equals(entry.jobRoot())) {
					try {
						result = agent(definition, workspace, tools, journal).resume(entry.conversationId(), prompt,
								done, FOLLOW_UP, MAX_FOLLOW_UPS);
					} catch (ExocortexAgent.ConversationGoneException gone) {
						LOGGER.info("Original conversation for {} is gone; repairing in a new one", name);
					}
				}
				if (result == null) {
					result = agent(definition, workspace, tools, journal).run(prompt, done, FOLLOW_UP, MAX_FOLLOW_UPS);
					ConversationLedger.record(worldRoot, name, result.conversationId(), jobRoot);
				}
			} catch (ExocortexAgent.SuspendedException suspended) {
				workspace.keep();
				throw suspended;
			}
			if (notSourceBug.get() != null && staged.get() == null) {
				environmentFaults.put(name + "|" + signature(report), System.currentTimeMillis());
				LOGGER.info("Repair of {} found no source bug: {}", name, notSourceBug.get());
				notifyPlayers(Component.literal(com.yeyito.littlechemistry.host.LcRuntime.prefixText() + definition.displayName()
						+ " was left unchanged: " + firstLine(notSourceBug.get())).withStyle(ChatFormatting.YELLOW));
				return false;
			}
			DynamicBehaviorCompiler.Compiled fixed = staged.get();
			if (fixed == null) throw new IOException("The repair ended without a verified fix");
			CompletableFuture<DynamicContentDefinition> published = new CompletableFuture<>();
			server.execute(() -> {
				try {
					published.complete(manager.replaceBehavior(name, fixed));
				} catch (Throwable failure) {
					published.completeExceptionally(failure);
				}
			});
			published.get();
			LOGGER.info("Repaired {} through conversation {}", name, result.conversationId());
			notifyPlayers(Component.literal(com.yeyito.littlechemistry.host.LcRuntime.prefixText()).withStyle(ChatFormatting.AQUA)
					.append(Component.literal("Repaired " + definition.displayName() + "; the fix is live.")
							.withStyle(ChatFormatting.GREEN)));
			return true;
		}
	}

	private static ExocortexAgent agent(DynamicContentDefinition definition, GenerationWorkspace workspace,
			ExocortexAgent.ToolExecutor tools, GenerationJob journal) {
		// Repairs run under the content's own host: its app (the original conversation lives there) and its name.
		com.yeyito.littlechemistry.host.RuntimeHost host =
				com.yeyito.littlechemistry.host.LcRuntime.hostOrFallback(definition.host());
		ExocortexAgent agent = new ExocortexAgent(new ExocortexAgent.Options("Repair " + definition.displayName(),
				SYSTEM_PROMPT.replace("Little Chemistry's", host.displayName() + "'s"), workspace.root(),
				ContentGenerationAgent.BUILTIN_TOOLS, toolDefinitions(), host.spec().model(), host.spec().effort(), "saved",
				host.exocortexApp()), tools)
				.timeLimit(journal == null ? ExocortexAgent.jobTimeLimit()
						: journal.remaining(ExocortexAgent.jobTimeLimit()));
		if (journal != null) {
			agent.checkpoints(journal::checkpoint);
			journal.attach(agent);
		}
		return agent;
	}

	static JsonArray toolDefinitions() {
		JsonObject empty = new JsonObject();
		empty.addProperty("type", "object");
		JsonObject classSchema = new JsonObject();
		classSchema.addProperty("type", "object");
		JsonObject properties = new JsonObject();
		JsonObject className = new JsonObject();
		className.addProperty("type", "string");
		properties.add("class", className);
		classSchema.add("properties", properties);
		JsonArray required = new JsonArray();
		required.add("class");
		classSchema.add("required", required);
		JsonArray tools = new JsonArray();
		tools.add(ExocortexAgent.tool("verify", "Compile the repaired GeneratedBehaviorImpl, validate it against the "
				+ "content, dry-run any LiveFeature (resolving every hook target), and on success publish the fix live "
				+ "to the server and every client. Repair every diagnostic and call again until it succeeds.",
				empty, 600_000));
		tools.add(ExocortexAgent.tool("class_source", "Decompile one runtime class (binary name, e.g. "
				+ "net.minecraft.world.entity.LivingEntity) into reference/classes/<package path>.java and return that "
				+ "path; then Read or Grep it.", classSchema, 120_000));
		tools.add(ExocortexAgent.tool("contract", "Return the live-feature contract (reference/contracts/live.md).",
				empty.deepCopy(), 30_000));
		JsonObject reasonSchema = classSchema.deepCopy();
		reasonSchema.getAsJsonObject("properties").remove("class");
		reasonSchema.getAsJsonObject("properties").add("reason", className.deepCopy());
		JsonArray reasonRequired = new JsonArray();
		reasonRequired.add("reason");
		reasonSchema.add("required", reasonRequired);
		tools.add(ExocortexAgent.tool("not_a_source_bug", "End the repair without changing the content because the "
				+ "failure is not caused by its source (e.g. one machine's broken install or class path). Give the "
				+ "evidence in one sentence.", reasonSchema, 30_000));
		return tools;
	}

	private static ExocortexAgent.ToolOutput notSourceBug(JsonObject input, AtomicReference<String> verdict) {
		String reason = input.has("reason") ? input.get("reason").getAsString().strip() : "";
		if (reason.isEmpty()) return ExocortexAgent.ToolOutput.error("reason is required");
		verdict.set(reason);
		return ExocortexAgent.ToolOutput.ok("{\"ok\":true,\"message\":\"Recorded; the content stays unchanged. "
				+ "End your turn with one short sentence.\"}");
	}

	private static ExocortexAgent.ToolOutput verify(GenerationWorkspace workspace, DynamicContentDefinition definition,
			String behaviorPath, AtomicReference<DynamicBehaviorCompiler.Compiled> staged) {
		try {
			Path file = workspace.root().resolve(behaviorPath);
			if (!Files.isRegularFile(file)) return ExocortexAgent.ToolOutput.error("Missing " + behaviorPath);
			DynamicBehaviorCompiler.Compiled compiled = checkReplacement(definition,
					workspace.compileBehavior(workspace.bundleHelpers(
							Files.readString(file, StandardCharsets.UTF_8), workspace.root())));
			requireKeptCapabilities(definition.behaviorSource(), compiled.source());
			staged.set(compiled);
			JsonObject output = new JsonObject();
			output.addProperty("ok", true);
			output.addProperty("verified", true);
			output.addProperty("message", "Compiled and validated; the fix is being published live now. "
					+ "End your turn with one short sentence.");
			return ExocortexAgent.ToolOutput.ok(PRETTY.toJson(output));
		} catch (Exception | LinkageError error) {
			JsonObject output = new JsonObject();
			output.addProperty("ok", false);
			output.addProperty("code", "VERIFICATION_FAILED");
			output.addProperty("message", error.getMessage() == null ? error.toString() : error.getMessage());
			return ExocortexAgent.ToolOutput.error(PRETTY.toJson(output));
		}
	}

	/** The checks every in-place behavior replacement passes, whether a repair agent or an operator restore made it. */
	static DynamicBehaviorCompiler.Compiled checkReplacement(DynamicContentDefinition definition,
			DynamicBehaviorCompiler.Compiled compiled) {
		WorkspaceGenerationVerifier.validateCapabilities(definition.type(), compiled.source());
		definition.withBehaviorSource(compiled.source());
		WorkspaceGenerationVerifier.validateLiveFeature(definition.name(), compiled);
		return compiled;
	}

	/** A repair may not drop a callback or LiveFeature the published content had: that removes promised behavior. */
	static void requireKeptCapabilities(String published, String fixed) {
		java.util.EnumSet<com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability> dropped =
				java.util.EnumSet.noneOf(com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability.class);
		dropped.addAll(com.yeyito.littlechemistry.behavior.DynamicBehaviorSource.capabilities(published));
		dropped.removeAll(com.yeyito.littlechemistry.behavior.DynamicBehaviorSource.capabilities(fixed));
		if (!dropped.isEmpty()) {
			throw new IllegalArgumentException("The fix removes " + dropped + ", which the published content "
					+ "implements. Removing a promised capability is not a fix: keep it and fix the cause, or call "
					+ "not_a_source_bug if the failure is not in this source.");
		}
	}

	/**
	 * Republishes {@code name}'s behavior from operator-supplied source through the same checks and in-place publish a
	 * repair uses (live on the server and every client, no restart). Used to restore features a bad repair removed.
	 * Compiles on the calling thread; publishes on the server thread and waits for it.
	 */
	public static DynamicContentDefinition republish(MinecraftServer server, String name, String source)
			throws Exception {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) throw new IOException("Dynamic content is not loaded");
		DynamicContentDefinition definition = manager.findDefinition(Engine.id(name));
		if (definition == null) throw new IOException("No generated content named " + name);
		DynamicBehaviorCompiler.Compiled compiled = checkReplacement(definition, DynamicBehaviorCompiler.compile(source));
		if (compiled.source().equals(definition.behaviorSource())) return definition;
		CompletableFuture<DynamicContentDefinition> published = new CompletableFuture<>();
		server.execute(() -> {
			try {
				published.complete(manager.replaceBehavior(name, compiled));
			} catch (Throwable failure) {
				published.completeExceptionally(failure);
			}
		});
		return published.get();
	}

	private static ExocortexAgent.ToolOutput classSource(GenerationWorkspace workspace, JsonObject input) {
		try {
			String className = input.has("class") ? input.get("class").getAsString().strip() : "";
			if (!className.matches("[A-Za-z_$][A-Za-z0-9_$.]{0,510}")) {
				return ExocortexAgent.ToolOutput.error("class must be a binary Java class name");
			}
			String outer = className.contains("$") ? className.substring(0, className.indexOf('$')) : className;
			String relative = "reference/classes/" + outer.replace('.', '/') + ".java";
			workspace.materializeReference(relative);
			if (!Files.isRegularFile(workspace.resolve(relative))) {
				return ExocortexAgent.ToolOutput.error("No runtime class named " + className);
			}
			return ExocortexAgent.ToolOutput.ok("{\"ok\":true,\"path\":\"" + relative + "\"}");
		} catch (IOException | RuntimeException error) {
			return ExocortexAgent.ToolOutput.error(error.getMessage());
		}
	}

	private static String prompt(DynamicContentDefinition definition, String behaviorPath, String report,
			Attempt attempt) {
		String again = "";
		if (attempt.afterRecentFix()) {
			again = attempt.sameFailureStreak() > 1
					? "Your previous fix is live but did not hold: the content failed again with the SAME error (fix " +
					"attempt " + attempt.sameFailureStreak() + " for it). Either the diagnosis was incomplete (re-read the "
					+ "exact Minecraft source on the failing path) or the fault is not in this source (then call "
					+ "not_a_source_bug).\n\n"
					: "Your previous fix is live and got past the earlier failure, but the content now fails "
					+ "differently.\n\n";
		}
		return again + """
				Your generated content "%s" (`%s`, %s) failed in the running game:

				```
				%s
				```

				This working directory is a repair workspace: `%s` is its current published behavior (the catalog's \
				canonical source), next to its factory and assets; the factory, textures, and definition stay as they \
				are. Find the cause (read the exact Minecraft source around the failing frames with `class_source`), fix \
				`GeneratedBehaviorImpl.java` while keeping every promised capability, and call `verify` until it \
				succeeds; if the cause is not in this source, call `not_a_source_bug` instead. \
				`verify` publishes the fix live to the server and every client; the content's items, blocks, and \
				entities keep working without a reload.""".formatted(definition.displayName(), definition.name(),
				definition.type().serializedName(), report.strip(), behaviorPath);
	}

	private void notifyPlayers(Component message) {
		server.execute(() -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (server.isSingleplayer() || server.getPlayerList().isOp(player.nameAndId())) {
					player.sendSystemMessage(message);
				}
			}
		});
	}

	private static String firstLine(String text) {
		if (text == null || text.isBlank()) return "unknown error";
		for (String line : text.strip().split("\n")) {
			String trimmed = line.strip();
			if (trimmed.startsWith("Where:") || trimmed.startsWith("Thread:") || trimmed.startsWith("Reported by")) continue;
			return trimmed.length() > 140 ? trimmed.substring(0, 139) + "…" : trimmed;
		}
		return text.strip();
	}
}
