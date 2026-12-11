package com.yeyito.littlechemistry.ai.exocortex;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

/**
 * Runs one model conversation on the user's Exocortex daemon, answering its app tool calls in this process, until the
 * caller's completion condition holds. Survives dropped connections and daemon restarts through the app session.
 */
public final class ExocortexAgent {
	public static final String MODEL = "claude-opus-5-5";
	public static final String MODEL_DISPLAY_NAME = "Opus 5.5";
	public static final String EFFORT = "high";
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/exocortex");
	private static final long RECONNECT_WINDOW_MILLIS = 10 * 60_000L;
	/** Minutes a generation or repair job may run before it is aborted; 0 means no limit. */
	public static final String TIME_LIMIT_PROPERTY = "littlechemistry.generationTimeLimitMinutes";
	private static final long DEFAULT_TIME_LIMIT_MINUTES = 30;

	/** Executes one app tool call. Runs on its own virtual thread; may block. */
	@FunctionalInterface
	public interface ToolExecutor {
		ToolOutput execute(String name, JsonObject input) throws Exception;
	}

	public record ToolOutput(String text, boolean error) {
		public static ToolOutput ok(String text) {
			return new ToolOutput(text, false);
		}

		public static ToolOutput error(String text) {
			return new ToolOutput(text, true);
		}
	}

	/** {@code app}: the Exocortex app name the conversation runs under (one per runtime host). */
	/**
	 * {@code systemBase}: Exocortex's system prompt base ({@code agent}, the default, adds the coding agent's preset;
	 * {@code none} sends exactly {@code systemPrompt}, for small tool-less calls).
	 */
	public record Options(String title, String systemPrompt, Path workingDirectory, List<String> builtinTools,
			JsonArray appTools, String model, String effort, String lifetime, String app, String systemBase) {
		public Options {
			if (app == null) app = ExocortexConnection.APP_NAME;
			if (systemBase == null) systemBase = "agent";
		}

		public Options(String title, String systemPrompt, Path workingDirectory, List<String> builtinTools,
				JsonArray appTools, String model, String effort, String lifetime, String app) {
			this(title, systemPrompt, workingDirectory, builtinTools, appTools, model, effort, lifetime, app, null);
		}

		public Options(String title, String systemPrompt, Path workingDirectory, List<String> builtinTools,
				JsonArray appTools, String model, String effort, String lifetime) {
			this(title, systemPrompt, workingDirectory, builtinTools, appTools, model, effort, lifetime,
					ExocortexConnection.APP_NAME);
		}
	}

	/** What happened: the conversation id (for the logs) and the last turn's final text. */
	public record Result(String conversationId, String finalText, int turns) {
	}

	/** The job ran past its time limit; its turn was aborted. The message is meant for the requesting player. */
	public static final class TimeLimitException extends IOException {
		public TimeLimitException(Duration limit) {
			super("it ran past the " + describe(limit) + " time limit and was stopped");
		}

		private static String describe(Duration limit) {
			long minutes = limit.toMinutes();
			return minutes >= 1 && limit.toSecondsPart() == 0 ? minutes + "-minute" : limit.toSeconds() + "-second";
		}
	}

	/**
	 * The time limit for one generation or repair job (all of its turns): {@value #TIME_LIMIT_PROPERTY} minutes,
	 * 30 by default; null when set to 0 (no limit).
	 */
	public static Duration jobTimeLimit() {
		long minutes = DEFAULT_TIME_LIMIT_MINUTES;
		String configured = System.getProperty(TIME_LIMIT_PROPERTY);
		if (configured != null && !configured.isBlank()) {
			try {
				minutes = Long.parseLong(configured.strip());
			} catch (NumberFormatException invalid) {
				LOGGER.warn("Ignoring -D{}={}: not a whole number of minutes", TIME_LIMIT_PROPERTY, configured);
			}
		}
		return minutes > 0 ? Duration.ofMinutes(minutes) : null;
	}

	/**
	 * Where a conversation stands, for a server that restarts mid-job to carry on with it: the conversation, the app
	 * session that owns it, and the prompt in flight ({@code startedAt} 0 until it is sent; resending the same
	 * {@code startedAt} is idempotent, see docs/app-api.md "Sessions, reconnecting and restarts").
	 */
	public record Checkpoint(String conversationId, String session, long startedAt, String prompt, int turn) {
	}

	/** The job was suspended (server stopping): the conversation keeps running in Exocortex and can be continued. */
	public static final class SuspendedException extends IOException {
		public SuspendedException() {
			super("The server stopped; the job continues after it restarts");
		}
	}

	private final Options options;
	private final ToolExecutor executor;
	private volatile ExocortexConnection connection;
	private volatile String conversationId;
	private volatile boolean suspended;
	private java.util.function.Consumer<Checkpoint> checkpoints = checkpoint -> {
	};
	private long lastStartedAt;
	private Duration timeLimit;
	private long deadlineNanos;

	public ExocortexAgent(Options options, ToolExecutor executor) {
		this.options = options;
		this.executor = executor;
	}

	/** Aborts the conversation's turn and fails with {@link TimeLimitException} once a run takes longer than this. */
	public ExocortexAgent timeLimit(Duration limit) {
		this.timeLimit = limit;
		return this;
	}

	public String conversationId() {
		return conversationId;
	}

	/** Hears every change of where the conversation stands (on the job's thread), to journal it. */
	public ExocortexAgent checkpoints(java.util.function.Consumer<Checkpoint> sink) {
		this.checkpoints = sink == null ? checkpoint -> {
		} : sink;
		return this;
	}

	/**
	 * Lets go of the conversation without aborting it (the server is stopping): the running call fails with
	 * {@link SuspendedException}, and Exocortex keeps the turn running for {@link #continueRun} after a restart.
	 */
	public void suspend() {
		suspended = true;
		ExocortexConnection current = connection;
		if (current != null) current.close();
	}

	public boolean suspended() {
		return suspended;
	}

	private void checkSuspended() throws SuspendedException {
		if (suspended) throw new SuspendedException();
	}

	private void checkpoint(long startedAt, String prompt, int turn) {
		ExocortexConnection current = connection;
		try {
			checkpoints.accept(new Checkpoint(conversationId, current == null ? null : current.session(), startedAt,
					prompt, turn));
		} catch (RuntimeException failure) {
			LOGGER.warn("Could not journal Exocortex conversation {}: {}", conversationId, failure.toString());
		}
	}

	/** A unique, increasing prompt time: the turn's identity across reconnects and restarts. */
	private long nextStartedAt() {
		long now = System.currentTimeMillis();
		lastStartedAt = Math.max(now, lastStartedAt + 1);
		return lastStartedAt;
	}

	/** A conversation id of our own, so a create sent before a restart can be recognized after it. */
	static String newConversationId() {
		String alphabet = "abcdefghijklmnopqrstuvwxyz0123456789";
		java.util.concurrent.ThreadLocalRandom random = java.util.concurrent.ThreadLocalRandom.current();
		StringBuilder id = new StringBuilder().append(System.currentTimeMillis()).append('-');
		for (int index = 0; index < 6; index++) id.append(alphabet.charAt(random.nextInt(alphabet.length())));
		return id.toString();
	}

	/**
	 * Sends {@code prompt}, then {@code followUp} after each turn that ends before {@code finished} holds, at most
	 * {@code maxFollowUps} times. Interrupting the calling thread aborts the turn.
	 */
	public Result run(String prompt, BooleanSupplier finished, String followUp, int maxFollowUps)
			throws IOException, InterruptedException {
		startClock();
		checkSuspended();
		connection = ExocortexConnection.open(options.app(), null, this::onEvent, error -> {
		});
		try {
			conversationId = newConversationId();
			checkpoint(0, prompt, 1);
			conversationId = create(conversationId);
			LOGGER.info("Exocortex conversation {} ({} {} effort)", conversationId, options.model(), options.effort());
			return turns(prompt, 0, 1, finished, followUp, maxFollowUps, null);
		} catch (IOException failure) {
			throw suspendedOr(failure);
		} finally {
			close();
		}
	}

	/** A failure caused by {@link #suspend()} closing the connection is a suspension, whatever the call saw. */
	private IOException suspendedOr(IOException failure) {
		return suspended && !(failure instanceof SuspendedException) ? new SuspendedException() : failure;
	}

	/**
	 * Carries on with a conversation a previous server process left running (see {@link Checkpoint}): reconnects with
	 * its app session (so unanswered tool calls come back), becomes its owner again, and resends the prompt in flight
	 * with the same {@code startedAt}, which Exocortex answers with that turn's result (at once when it ended while
	 * the server was down) instead of starting it twice. {@code afterFirstResult} runs once that result is in, before
	 * {@code finished} is checked. Fails with {@link ConversationGoneException} when the conversation no longer exists.
	 */
	public Result continueRun(Checkpoint saved, BooleanSupplier finished, String followUp, int maxFollowUps,
			Runnable afterFirstResult) throws IOException, InterruptedException {
		conversationId = saved.conversationId();
		lastStartedAt = Math.max(lastStartedAt, saved.startedAt());
		startClock();
		checkSuspended();
		connection = ExocortexConnection.open(options.app(), saved.session(), this::onEvent, error -> {
		});
		try {
			JsonObject answer = attach();
			if (!"app_conversation_attached".equals(ExocortexConnection.string(answer, "type"))) {
				throw new ConversationGoneException("Could not continue conversation " + conversationId + ": "
						+ ExocortexConnection.string(answer, "message"));
			}
			lastTurnResult = answer.get("lastTurnResult") instanceof JsonObject last ? last : null;
			LOGGER.info("Continuing Exocortex conversation {} after a restart (turn {}, {})", conversationId,
					saved.turn(), saved.startedAt() == 0 ? "not sent yet" : "sent at " + saved.startedAt());
			return turns(saved.prompt(), saved.startedAt(), Math.max(1, saved.turn()), finished, followUp,
					maxFollowUps, afterFirstResult);
		} catch (IOException failure) {
			throw suspendedOr(failure);
		} finally {
			close();
		}
	}

	private JsonObject attach() throws IOException, InterruptedException {
		JsonObject attach = new JsonObject();
		attach.addProperty("type", "attach_app_conversation");
		attach.addProperty("convId", conversationId);
		JsonObject tools = new JsonObject();
		tools.add("app", options.appTools() == null ? new JsonArray() : options.appTools());
		attach.add("tools", tools);
		return await(connection.request(attach), 30);
	}

	/** The saved conversation no longer exists in Exocortex (deleted), so a caller can start a new one. */
	public static final class ConversationGoneException extends IOException {
		public ConversationGoneException(String message) {
			super(message);
		}
	}

	/**
	 * Continues an existing saved app conversation of this app: becomes its owner, replaces its app tools with
	 * {@link Options#appTools()}, and runs turns exactly like {@link #run}.
	 */
	public Result resume(String existingConversationId, String prompt, BooleanSupplier finished, String followUp,
			int maxFollowUps) throws IOException, InterruptedException {
		conversationId = existingConversationId;
		startClock();
		checkSuspended();
		connection = ExocortexConnection.open(options.app(), null, this::onEvent, error -> {
		});
		try {
			JsonObject answer = attach();
			if (!"app_conversation_attached".equals(ExocortexConnection.string(answer, "type"))) {
				throw new ConversationGoneException("Could not continue conversation " + existingConversationId + ": "
						+ ExocortexConnection.string(answer, "message"));
			}
			if (answer.getAsJsonObject("conversation") instanceof JsonObject info && info.has("streaming")
					&& info.get("streaming").getAsBoolean()) {
				throw new IOException("Conversation " + existingConversationId + " is still running a turn");
			}
			LOGGER.info("Continuing Exocortex conversation {}", existingConversationId);
			return turns(prompt, 0, 1, finished, followUp, maxFollowUps, null);
		} catch (IOException failure) {
			throw suspendedOr(failure);
		} finally {
			close();
		}
	}

	private Result turns(String prompt, long resendStartedAt, int firstTurn, BooleanSupplier finished, String followUp,
			int maxFollowUps, Runnable afterFirstResult) throws IOException, InterruptedException {
		String text = prompt;
		long startedAt = resendStartedAt;
		for (int turn = firstTurn; ; turn++) {
			if (startedAt == 0) startedAt = nextStartedAt();
			checkpoint(startedAt, text, turn);
			JsonObject result = turn(text, startedAt);
			startedAt = 0;
			if (afterFirstResult != null) {
				Runnable hook = afterFirstResult;
				afterFirstResult = null;
				hook.run();
			}
			String stop = ExocortexConnection.string(result, "stopReason");
			String finalText = ExocortexConnection.string(result, "text");
			if (finished.getAsBoolean()) return new Result(conversationId, finalText, turn);
			if ("error".equals(stop)) {
				throw new IOException("The model turn failed: " + ExocortexConnection.string(result, "error"));
			}
			if ("aborted".equals(stop)) throw new IOException("The model turn was aborted");
			if (turn > maxFollowUps) {
				throw new IOException(options.model() + " ended " + turn + " turns without finishing the job");
			}
			text = followUp;
		}
	}

	private void startClock() {
		deadlineNanos = timeLimit == null ? 0 : System.nanoTime() + timeLimit.toNanos();
	}

	private void checkTimeLimit() throws TimeLimitException {
		if (deadlineNanos == 0 || System.nanoTime() - deadlineNanos < 0) return;
		LOGGER.warn("Exocortex conversation {} ran past its {} limit; aborting it", conversationId, timeLimit);
		abort();
		throw new TimeLimitException(timeLimit);
	}

	private void close() {
		ExocortexConnection current = connection;
		if (current == null) return;
		if ("ephemeral".equals(options.lifetime())) current.endSession();
		else current.close();
	}

	private String create(String convId) throws IOException, InterruptedException {
		JsonObject create = new JsonObject();
		create.addProperty("type", "new_conversation");
		create.addProperty("convId", convId);
		create.addProperty("lifetime", options.lifetime() == null ? "saved" : options.lifetime());
		create.addProperty("provider", "anthropic");
		create.addProperty("model", options.model());
		create.addProperty("effort", options.effort());
		if (options.title() != null) create.addProperty("title", truncate(options.title(), 80));
		JsonObject system = new JsonObject();
		system.addProperty("base", options.systemBase());
		system.addProperty("text", options.systemPrompt());
		create.add("system", system);
		if (options.workingDirectory() != null) {
			create.addProperty("cwd", options.workingDirectory().toAbsolutePath().toString());
		}
		JsonObject tools = new JsonObject();
		JsonArray builtin = new JsonArray();
		options.builtinTools().forEach(builtin::add);
		tools.add("builtin", builtin);
		tools.add("app", options.appTools() == null ? new JsonArray() : options.appTools());
		create.add("tools", tools);
		// -Dlittlechemistry.generationSandbox=false runs the tools unconfined (a host without bubblewrap/Seatbelt).
		if (options.workingDirectory() != null && options.builtinTools().contains("bash")
				&& !"false".equalsIgnoreCase(System.getProperty("littlechemistry.generationSandbox"))) {
			create.add("sandbox", jobSandbox());
		}
		JsonObject answer = await(connection.request(create), 30);
		if (!"conversation_created".equals(ExocortexConnection.string(answer, "type"))) {
			throw new IOException("Exocortex could not create the conversation: "
					+ ExocortexConnection.string(answer, "message"));
		}
		return ExocortexConnection.string(answer, "convId");
	}

	/**
	 * Exocortex's tool sandbox for a job workspace: the model's shell and file tools write only inside it, the engine's
	 * inputs stay read-only, and there is no network. Prompts carry player-chosen text (anvil names reach recipe
	 * context), so the model's tools must not be able to change or exfiltrate anything on the host.
	 */
	static JsonObject jobSandbox() {
		JsonObject sandbox = new JsonObject();
		JsonArray readOnly = new JsonArray();
		for (String path : List.of("reference", "existing", ".existing-sourcepath", "request.json")) readOnly.add(path);
		sandbox.add("readOnly", readOnly);
		JsonArray hidden = new JsonArray();
		String home = System.getProperty("user.home");
		if (home != null && !home.isBlank()) {
			for (String secret : List.of(".ssh", ".gnupg", ".aws", ".config/gcloud", ".netrc")) {
				hidden.add(Path.of(home, secret).toString());
			}
		}
		sandbox.add("hidden", hidden);
		sandbox.addProperty("network", false);
		return sandbox;
	}

	/** Sends one prompt and waits for its turn result, reconnecting and re-sending (idempotently) if the link drops. */
	private JsonObject turn(String text, long startedAt) throws IOException, InterruptedException {
		JsonObject send = new JsonObject();
		send.addProperty("type", "send_message");
		send.addProperty("convId", conversationId);
		send.addProperty("text", text);
		send.addProperty("startedAt", startedAt);
		send.addProperty("awaitResult", true);
		long deadline = 0;
		while (true) {
			checkSuspended();
			checkTimeLimit();
			CompletableFuture<JsonObject> answer = connection.request(send);
			try {
				JsonObject result = awaitInterruptibly(answer);
				if ("error".equals(ExocortexConnection.string(result, "type"))) {
					String message = ExocortexConnection.string(result, "message");
					JsonObject known = unknownResult(message, startedAt);
					if (known != null) return known;
					throw new IOException("Exocortex refused the prompt: " + message);
				}
				return result;
			} catch (ExecutionException failure) {
				checkSuspended();
				if (deadline == 0) deadline = System.currentTimeMillis() + RECONNECT_WINDOW_MILLIS;
				if (System.currentTimeMillis() > deadline) {
					throw new IOException("Lost the Exocortex connection: " + failure.getCause().getMessage(), failure);
				}
				LOGGER.warn("Exocortex connection lost during {}; reconnecting", conversationId);
				Thread.sleep(2_000);
				reconnect();
			}
		}
	}

	/**
	 * The turn a resent prompt already ran, when Exocortex no longer has its result to answer with (it ended and is not
	 * the latest, or the daemon crashed): the attach answer's last turn result when it is that turn, else an ended turn
	 * with unknown text, so the job checks its own state and follows up. Null for any other refusal.
	 */
	private JsonObject unknownResult(String message, long startedAt) {
		if (message == null || !message.contains("sent before")) return null;
		JsonObject last = lastTurnResult;
		if (last != null && String.valueOf(startedAt).equals(ExocortexConnection.string(last, "turnId"))) return last;
		JsonObject ended = new JsonObject();
		ended.addProperty("type", "turn_result");
		ended.addProperty("stopReason", "end_turn");
		ended.addProperty("text", "");
		LOGGER.info("Exocortex no longer knows how turn {} of {} ended; checking the job's own state", startedAt,
				conversationId);
		return ended;
	}

	private volatile JsonObject lastTurnResult;

	private void reconnect() throws InterruptedException {
		String session = connection.session();
		connection.close();
		try {
			checkSuspended();
			ExocortexConnection reopened = ExocortexConnection.open(options.app(), session, this::onEvent, error -> {
			});
			connection = reopened;
			JsonObject answer = attach();
			if (answer.get("lastTurnResult") instanceof JsonObject last) lastTurnResult = last;
			if (suspended) reopened.close();
		} catch (IOException error) {
			LOGGER.warn("Exocortex reconnect failed: {}", error.getMessage());
		}
	}

	private JsonObject awaitInterruptibly(CompletableFuture<JsonObject> answer)
			throws IOException, InterruptedException, ExecutionException {
		while (true) {
			try {
				return answer.get(1, TimeUnit.SECONDS);
			} catch (TimeoutException waiting) {
				checkSuspended();
				checkTimeLimit();
				if (Thread.currentThread().isInterrupted()) {
					abort();
					throw new InterruptedException("Generation was cancelled");
				}
			} catch (InterruptedException interrupted) {
				abort();
				throw interrupted;
			}
		}
	}

	/**
	 * Best effort: stops the running turn of a conversation a journaled job is leaving behind (it starts over in a new
	 * one, e.g. because its workspace was lost), so the old turn does not keep working for nobody.
	 */
	public static void abandon(Checkpoint saved) {
		abandon(saved, ExocortexConnection.APP_NAME);
	}

	/** As above for a conversation that runs under app {@code app}. */
	public static void abandon(Checkpoint saved, String app) {
		if (saved == null || saved.session() == null || saved.conversationId() == null) return;
		try (ExocortexConnection connection = ExocortexConnection.open(app, saved.session(), event -> {
		}, error -> {
		})) {
			JsonObject abort = new JsonObject();
			abort.addProperty("type", "abort");
			abort.addProperty("convId", saved.conversationId());
			connection.send(abort);
		} catch (IOException | RuntimeException ignored) {
			// Exocortex is unreachable or the conversation is gone: nothing is left running.
		}
	}

	private void abort() {
		try {
			JsonObject abort = new JsonObject();
			abort.addProperty("type", "abort");
			abort.addProperty("convId", conversationId);
			connection.send(abort);
		} catch (IOException | RuntimeException ignored) {
			// The conversation stays in the daemon; nothing else to clean up here.
		}
	}

	private static JsonObject await(CompletableFuture<JsonObject> answer, int seconds)
			throws IOException, InterruptedException {
		try {
			return answer.get(seconds, TimeUnit.SECONDS);
		} catch (ExecutionException | TimeoutException error) {
			throw new IOException("Exocortex did not answer: " + error.getMessage(), error);
		}
	}

	private void onEvent(JsonObject event) {
		String type = ExocortexConnection.string(event, "type");
		if (!"app_tool_call".equals(type)) return;
		String convId = ExocortexConnection.string(event, "convId");
		if (convId == null || !convId.equals(conversationId)) return;
		String callId = ExocortexConnection.string(event, "callId");
		String name = ExocortexConnection.string(event, "name");
		JsonObject input = event.has("input") && event.get("input").isJsonObject()
				? event.getAsJsonObject("input") : new JsonObject();
		// Exocortex sends an unanswered call again to an owner that comes back, on the reconnect and on the attach:
		// run each call once. A repeat of one still running is answered when it finishes; a repeat of one already
		// answered (the answer was lost with the connection) gets the same answer again.
		CompletableFuture<ToolOutput> previous = calls.get(callId);
		if (previous != null) {
			if (previous.isDone()) reply(convId, callId, name, previous.join());
			return;
		}
		CompletableFuture<ToolOutput> call = new CompletableFuture<>();
		if (calls.putIfAbsent(callId, call) != null) return;
		Thread.ofVirtual().name("Little Chemistry tool " + name).start(() -> {
			ToolOutput output;
			try {
				output = executor.execute(name, input);
			} catch (Throwable failure) {
				output = ToolOutput.error(failure.getClass().getSimpleName() + ": " + failure.getMessage());
			}
			call.complete(output);
			reply(convId, callId, name, output);
		});
	}

	private final java.util.Map<String, CompletableFuture<ToolOutput>> calls = new java.util.concurrent.ConcurrentHashMap<>();

	private void reply(String convId, String callId, String name, ToolOutput output) {
		JsonObject reply = new JsonObject();
		reply.addProperty("type", "app_tool_result");
		reply.addProperty("convId", convId);
		reply.addProperty("callId", callId);
		reply.addProperty("output", output.text() == null ? "" : output.text());
		reply.addProperty("isError", output.error());
		try {
			connection.send(reply);
		} catch (IOException error) {
			LOGGER.warn("Could not return {} result; the daemon re-sends the call after reconnecting", name);
		}
	}

	/** One tool-less request, for the in-game question command. */
	public static String ask(String systemPrompt, String question, String effort) throws IOException, InterruptedException {
		ExocortexAgent agent = new ExocortexAgent(new Options("Little Chemistry question", systemPrompt, null,
				List.of(), new JsonArray(), MODEL, effort, "ephemeral"), (name, input) -> ToolOutput.error("No tools"));
		return agent.run(question, () -> true, "", 0).finalText();
	}

	private static String truncate(String text, int limit) {
		return text.length() <= limit ? text : text.substring(0, limit - 1) + "…";
	}

	/** One app tool definition for {@link Options#appTools()}. */
	public static JsonObject tool(String name, String description, JsonObject inputSchema, long timeoutMillis) {
		JsonObject tool = new JsonObject();
		tool.addProperty("name", name);
		tool.addProperty("description", description);
		tool.add("inputSchema", inputSchema);
		tool.addProperty("timeoutMs", timeoutMillis);
		return tool;
	}
}
