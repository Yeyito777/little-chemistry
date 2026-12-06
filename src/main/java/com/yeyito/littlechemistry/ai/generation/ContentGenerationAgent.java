package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent;
import com.yeyito.littlechemistry.content.DynamicArmorSlot;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;
import com.yeyito.littlechemistry.crafting.WorkstationRecipeRejection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Runs the content model as a coding agent inside one world's real generated-mod source workspace, through an
 * Exocortex app conversation: the model uses its own file and shell tools there, and calls back into the game for
 * contracts, texture references, class sources, and the final {@code verify}.
 */
public final class ContentGenerationAgent {
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/generation");
	private static final int MAX_FOLLOW_UPS = 4;
	static final List<String> BUILTIN_TOOLS = List.of("bash", "read", "write", "edit", "glob", "grep");
	/*
	 * Keep the high-priority prompt universal and concise. Result- and capability-specific contracts are delivered by the
	 * contract tool after selection; never duplicate their details here or in the initial query.
	 */
	static final String SYSTEM_PROMPT = """
			You are Little Chemistry's autonomous world-mod coding agent, running inside a live Minecraft 26.3 game. Players
			craft unknown recipes and you invent and implement the result as real Java that the game compiles and loads
			immediately, with no restart. Your working directory is this job's workspace:

			- `request.json`: the request; `existing/`: read-only source of everything already invented in this world;
			- `reference/`: `reference/API.md` (start here), `contracts/` (focused authoring contracts), `classes/INDEX.txt` (every
			  runtime class; decompile one with the `class_source` tool), `vanilla/` (texture and GUI-sprite indexes);
			- writable `<category>/<id>/` (`items/`, `blocks/` also for workstations, `armors/`, `entities/`; `contract` writes
			  the skeleton) plus `textures/`, `particles/`, `helpers/`.

			Work like a capable engineer: understand the request, choose the result (write `.littlechemistry/result.json`,
			then call `contract`), read exact source instead of guessing APIs, author ordinary Java, then call `verify` and
			repair every diagnostic until it succeeds. Edit only inside this workspace. Your Read tool shows PNG files as
			images: paint textures as PNGs under `textures/<id>/` (e.g. with a python script) and load them with
			`DynamicTextureSpec.fromPng`, then call `preview` and Read its renders before `verify`; fix what looks wrong.

			Nothing about the game is off limits. Beyond the content's own callbacks, its behavior may implement `LiveFeature`
			to hook any Minecraft method in the running game (reference/contracts/live.md), so implement what the concept
			truly implies rather than a weaker approximation. When `verify` succeeds the result is staged: end your turn
			immediately with one short sentence, without further edits.
			""";
	static final String FOLLOW_UP = """
			The job is not finished: `verify` has not succeeded yet (or you stopped before calling it). Continue the same \
			job in this workspace, repair whatever remains, and call `verify` until it succeeds.""";

	/** Times a result that passed {@code verify} but would not commit goes back to the model before the job fails. */
	static final int MAX_COMMIT_REPAIRS = 2;
	static final String COMMIT_REJECTED = """
			`verify` succeeded, but the game could not add the staged result to the world: %s
			Nothing was added. Fix this in the same workspace and call `verify` again until it succeeds.""";

	private final java.util.function.Consumer<String> notice;

	public ContentGenerationAgent() {
		this(null);
	}

	/** {@code notice} hears plain-language progress meant for the requesting players (any thread). */
	public ContentGenerationAgent(java.util.function.Consumer<String> notice) {
		this.notice = notice == null ? message -> {
		} : notice;
	}

	public GeneratedContentSpec generate(DynamicContentType type, DynamicArmorSlot requestedArmorSlot,
			String requestedName) throws IOException, InterruptedException {
		return generate(type, requestedArmorSlot, requestedName, null);
	}

	/** As above, journaled as {@code job} so a server restart carries it on (null: not journaled). */
	public GeneratedContentSpec generate(DynamicContentType type, DynamicArmorSlot requestedArmorSlot,
			String requestedName, GenerationJob job) throws IOException, InterruptedException {
		return run(GenerationRequest.fixed(type, requestedArmorSlot, requestedName, 1, null), job).content();
	}

	public GeneratedContentSpec generate(DynamicContentType type, String requestedName)
			throws IOException, InterruptedException {
		return generate(type, null, requestedName);
	}

	WorkspaceGenerationVerifier.VerifiedGeneration generateRecipe(JsonObject recipeContext, String workstationPolicy,
			JsonObject recipeDataSchema, GenerationJob job) throws IOException, InterruptedException {
		return run(GenerationRequest.recipe(recipeContext, workstationPolicy, recipeDataSchema), job);
	}

	/** The conversation of a journaled job is gone: the job starts over on the same request. */
	private static final class StartOver extends Exception {
		StartOver(String message) {
			super(message);
		}
	}

	private WorkspaceGenerationVerifier.VerifiedGeneration run(GenerationRequest request, GenerationJob job)
			throws IOException, InterruptedException {
		while (true) {
			try {
				return attempt(request, job);
			} catch (StartOver over) {
				if (job.attempts() >= GenerationJob.MAX_ATTEMPTS) {
					throw new IOException("its AI conversation was lost " + job.attempts() + " times");
				}
				LOGGER.info("{}: {}; starting it over on the same request", job, over.getMessage());
				ExocortexAgent.abandon(job.checkpoint());
				job.startOver();
				notice.accept("The AI's conversation for this job did not survive the restart; starting it over.");
			}
		}
	}

	private WorkspaceGenerationVerifier.VerifiedGeneration attempt(GenerationRequest request, GenerationJob job)
			throws IOException, InterruptedException, StartOver {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) throw new IOException("Dynamic content is not available yet");
		long opening = System.nanoTime();
		ExocortexAgent.Checkpoint saved = job == null ? null : job.checkpoint();
		GenerationWorkspace reopened = null;
		if (saved != null && job.workspace() != null) {
			reopened = GenerationWorkspace.reopen(manager.generationWorkspaceRoot(), job.workspace());
			if (reopened == null) throw new StartOver("its workspace " + job.workspace() + " is gone");
		}
		boolean continuing = reopened != null;
		try (GenerationWorkspace workspace = continuing ? reopened
				: GenerationWorkspace.open(manager.generationWorkspaceRoot(), request)) {
			if (job != null && !continuing) job.workspace(workspace.root());
			LOGGER.info("Generation workspace {} ready in {} ms{}", workspace.jobId(),
					(System.nanoTime() - opening) / 1_000_000, continuing ? " (continuing " + job + ")" : "");
			RecipeVisualReferences.Bundle visualReferences = RecipeVisualReferences.forRequest(request.recipeContext());
			String entityReferences = visualReferences.entityReferenceSection(workspace.root());
			GeneralistGenerationTools toolset = new GeneralistGenerationTools(workspace, request, entityReferences);
			String initialReferences = visualReferences.promptSection(workspace.root());
			if (request.fixedType() == DynamicContentType.ENTITY) initialReferences += entityReferences;
			AtomicReference<WorkspaceGenerationVerifier.VerifiedGeneration> staged = new AtomicReference<>();
			AtomicReference<WorkstationRecipeRejection> rejected = new AtomicReference<>();
			AtomicReference<ExistingResult> existing = new AtomicReference<>();
			// Set once the job has failed (time limit, abort): a verify still running then must not stage a result.
			java.util.concurrent.atomic.AtomicBoolean abandoned = new java.util.concurrent.atomic.AtomicBoolean();
			ExocortexAgent.ToolExecutor tools = (name, input) -> {
						GeneralistGenerationTools.ToolResult result = toolset.executeApp(name, input);
						synchronized (staged) {
							if (abandoned.get() && result.verified() != null) {
								GenerationWorkspace.discardPending(result.verified().content());
								return new ExocortexAgent.ToolOutput("{\"ok\":false,\"message\":\"This job was stopped.\"}",
										true);
							}
							if (result.verified() != null) {
								existing.set(null);
								WorkspaceGenerationVerifier.VerifiedGeneration previous = staged.getAndSet(result.verified());
								if (previous != null && previous != result.verified()) {
									GenerationWorkspace.discardPending(previous.content());
								}
								result.output().addProperty("next",
										"Staged. Your job is complete: end your turn now with one short sentence.");
							}
							if (result.rejection() != null) rejected.set(result.rejection());
							if (result.existing() != null) {
								// The latest verified choice wins: reusing an item drops content staged earlier.
								WorkspaceGenerationVerifier.VerifiedGeneration previous = staged.getAndSet(null);
								if (previous != null) GenerationWorkspace.discardPending(previous.content());
								existing.set(result.existing());
								result.output().addProperty("next",
										"Accepted. Your job is complete: end your turn now with one short sentence.");
							}
						}
						boolean ok = result.output().has("ok") && result.output().get("ok").getAsBoolean();
						return new ExocortexAgent.ToolOutput(PRETTY.toJson(result.output()), !ok);
					};
			ExocortexAgent agent = new ExocortexAgent(new ExocortexAgent.Options(
					title(request), SYSTEM_PROMPT, workspace.root(), BUILTIN_TOOLS,
					GeneralistGenerationTools.appToolDefinitions(), ExocortexAgent.MODEL, ExocortexAgent.EFFORT, "saved"),
					tools).timeLimit(job == null ? ExocortexAgent.jobTimeLimit() : job.remaining(ExocortexAgent.jobTimeLimit()));
			if (job != null) {
				agent.checkpoints(job::checkpoint);
				job.attach(agent);
			}
			try {
				java.util.function.BooleanSupplier finished = () -> staged.get() != null || rejected.get() != null
						|| existing.get() != null;
				ExocortexAgent.Result result;
				if (continuing) {
					try {
						// A verify that passed before the restart staged nothing in this process: check the
						// workspace ourselves once the turn is over instead of asking the model to verify again.
						result = agent.continueRun(saved, finished, FOLLOW_UP, MAX_FOLLOW_UPS,
								() -> verifyAfterRestart(tools, finished));
					} catch (ExocortexAgent.ConversationGoneException gone) {
						throw new StartOver(gone.getMessage());
					}
				} else {
					result = agent.run(request.userPrompt(initialReferences), finished, FOLLOW_UP, MAX_FOLLOW_UPS);
				}
				LOGGER.info("Generation conversation {} finished after {} turn(s)", result.conversationId(), result.turns());
				// Safety net: verify builds what commit builds, but the live catalog may have moved since (slots taken).
				// A result the game would refuse goes back to the same conversation instead of ending the job empty.
				for (int repair = 1; ; repair++) {
					WorkspaceGenerationVerifier.VerifiedGeneration candidate = staged.get();
					if (candidate == null) break;
					String problem = commitProblem(candidate);
					if (problem == null) break;
					synchronized (staged) {
						if (staged.compareAndSet(candidate, null)) GenerationWorkspace.discardPending(candidate.content());
					}
					LOGGER.warn("Generation conversation {}: verified result would not commit ({}): {}",
							result.conversationId(), repair <= MAX_COMMIT_REPAIRS ? "sent back" : "giving up", problem);
					if (repair > MAX_COMMIT_REPAIRS) {
						throw new IOException("The result passed verification but the game could not add it: " + problem);
					}
					notice.accept("The result failed a final check (" + problem + "); the AI is fixing it.");
					result = agent.resume(result.conversationId(), COMMIT_REJECTED.formatted(problem), finished,
							FOLLOW_UP, MAX_FOLLOW_UPS);
				}
				WorkspaceGenerationVerifier.VerifiedGeneration verified = staged.get();
				if (verified != null) {
					ConversationLedger.record(workspace.worldRoot(), DynamicContentManager.normalizeIdentifier(
							verified.displayName()), result.conversationId(), workspace.root());
				}
			} catch (IOException | InterruptedException | RuntimeException | StartOver failure) {
				synchronized (staged) {
					abandoned.set(true);
					WorkspaceGenerationVerifier.VerifiedGeneration pending = staged.get();
					if (pending != null) GenerationWorkspace.discardPending(pending.content());
				}
				// Suspended for a restart: the conversation goes on in Exocortex and needs this directory after it.
				if (failure instanceof ExocortexAgent.SuspendedException) workspace.keep();
				throw failure;
			}
			if (rejected.get() != null) throw new RecipeRejectedException(rejected.get());
			if (existing.get() != null && staged.get() == null) throw new ExistingResultChosenException(existing.get());
			return staged.get();
		}
	}

	/** Runs {@code verify} on the restored workspace when the resumed turn ended without a staged result. */
	private static void verifyAfterRestart(ExocortexAgent.ToolExecutor tools,
			java.util.function.BooleanSupplier finished) {
		if (finished.getAsBoolean()) return;
		try {
			ExocortexAgent.ToolOutput output = tools.execute("verify", new JsonObject());
			LOGGER.info("Verified the restored workspace after a restart: {}", output.error() ? "not yet" : "staged");
		} catch (Exception failure) {
			LOGGER.info("Could not verify the restored workspace after a restart: {}", failure.toString());
		}
	}

	/**
	 * What the server-thread commit would reject in this verified result right now, or null. Runs the commit's own check
	 * on the server thread against the live catalog; when no server answers it defers to the commit.
	 */
	private static String commitProblem(WorkspaceGenerationVerifier.VerifiedGeneration verified)
			throws InterruptedException {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null || manager.server() == null) return null;
		java.util.concurrent.CompletableFuture<String> answer = new java.util.concurrent.CompletableFuture<>();
		try {
			manager.server().execute(() -> {
				try {
					answer.complete(manager.commitProblem(verified.type(), verified.armorSlot(), verified.displayName(),
							verified.content()));
				} catch (Throwable failure) {
					answer.completeExceptionally(failure);
				}
			});
			return answer.get(COMMIT_CHECK_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
		} catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException
				| java.util.concurrent.RejectedExecutionException unavailable) {
			LOGGER.warn("Could not pre-check the commit of {}: {}", verified.displayName(), unavailable.toString());
			return null;
		}
	}

	private static final long COMMIT_CHECK_SECONDS = 60;

	private static String title(GenerationRequest request) {
		if (!request.flexible()) return "Create " + request.fixedDisplayName();
		JsonObject context = request.recipeContext();
		String type = context != null && context.has("recipeType") ? context.get("recipeType").getAsString() : "recipe";
		return "Invent " + type + " result";
	}

	private static final com.google.gson.Gson PRETTY = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
}
