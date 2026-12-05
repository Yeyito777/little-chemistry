package com.yeyito.littlechemistry.npc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.ai.exocortex.ExocortexConnection;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * NPC replies through the Exocortex app API. All NPC conversations share one app connection. Each is an
 * {@code ephemeral} conversation (memory only, never in the sidebar or on disk) with a custom system prompt (base
 * {@code none}: no Claude Code preset, CLAUDE.md, memories or skills), no built-in or app tools at all, and the default
 * tool sandbox (writes nowhere outside its own temporary directory, no network), so a player who talks the model
 * into anything still reaches nothing. Model, effort and the API-credit policy come from {@link NpcConfig}.
 */
public final class ExocortexNpcModel implements NpcModel {
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/npc");
	private final Supplier<NpcConfig> config;
	private final Map<String, Long> contextTokens = new ConcurrentHashMap<>();
	private ExocortexConnection connection;
	private String session;

	public ExocortexNpcModel(Supplier<NpcConfig> config) {
		this.config = config;
	}

	/** The create command, as sent: no tools, ephemeral, sandboxed, custom system prompt. */
	static JsonObject createCommand(NpcConfig config, String title, String systemPrompt) {
		JsonObject create = new JsonObject();
		create.addProperty("type", "new_conversation");
		create.addProperty("lifetime", "ephemeral");
		create.addProperty("provider", "anthropic");
		create.addProperty("model", config.model());
		create.addProperty("effort", config.effort());
		create.addProperty("title", title.length() <= 80 ? title : title.substring(0, 79) + "…");
		JsonObject system = new JsonObject();
		system.addProperty("base", "none");
		system.addProperty("text", systemPrompt);
		create.add("system", system);
		JsonObject tools = new JsonObject();
		tools.add("builtin", new JsonArray());
		tools.add("app", new JsonArray());
		create.add("tools", tools);
		create.addProperty("sandbox", true);
		JsonObject route = new JsonObject();
		route.addProperty("credits", config.credits());
		route.addProperty("whenLimited", "error");
		create.add("route", route);
		return create;
	}

	@Override
	public String open(String title, String systemPrompt) throws IOException, InterruptedException {
		JsonObject answer = await(connection().request(createCommand(config.get(), title, systemPrompt)), 30);
		if (!"conversation_created".equals(string(answer, "type"))) {
			throw new IOException("Exocortex could not start the NPC conversation: " + string(answer, "message"));
		}
		return string(answer, "convId");
	}

	@Override
	public Turn send(String conversation, String text, Duration timeout) throws IOException, InterruptedException {
		JsonObject send = new JsonObject();
		send.addProperty("type", "send_message");
		send.addProperty("convId", conversation);
		send.addProperty("text", text);
		send.addProperty("startedAt", System.currentTimeMillis());
		send.addProperty("awaitResult", true);
		contextTokens.remove(conversation);
		CompletableFuture<JsonObject> answer = connection().request(send);
		JsonObject result;
		try {
			result = answer.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
		} catch (TimeoutException slow) {
			abort(conversation);
			throw new IOException("the reply took longer than " + timeout.toSeconds() + " s");
		} catch (ExecutionException lost) {
			dropConnection();
			throw new IOException("lost the Exocortex connection", lost.getCause());
		}
		if ("error".equals(string(result, "type"))) {
			String message = String.valueOf(string(result, "message"));
			if (message.toLowerCase(java.util.Locale.ROOT).contains("not found")
					|| message.toLowerCase(java.util.Locale.ROOT).contains("no such")) {
				throw new GoneException(message);
			}
			throw new IOException(message);
		}
		String stop = string(result, "stopReason");
		if ("error".equals(stop)) {
			throw new IOException(result.has("limited") ? "the model is at its usage limit"
					: "the model failed: " + string(result, "error"));
		}
		if ("aborted".equals(stop)) throw new IOException("the reply was aborted");
		long output = 0;
		long duration = 0;
		if (result.get("usage") instanceof JsonObject usage) {
			output = usage.has("outputTokens") ? usage.get("outputTokens").getAsLong() : 0;
			duration = usage.has("durationMs") ? usage.get("durationMs").getAsLong() : 0;
		}
		Long context = contextTokens.remove(conversation);
		return new Turn(String.valueOf(string(result, "text")), output, context == null ? 0 : context, duration,
				"api-credits".equals(string(result, "billing")));
	}

	@Override
	public void close(String conversation) {
		if (conversation == null) return;
		contextTokens.remove(conversation);
		try {
			JsonObject delete = new JsonObject();
			delete.addProperty("type", "delete_conversation");
			delete.addProperty("convId", conversation);
			connection().request(delete).get(10, TimeUnit.SECONDS);
		} catch (Exception ignored) {
			// An ephemeral conversation also ends with the session.
		}
	}

	private void abort(String conversation) {
		try {
			JsonObject abort = new JsonObject();
			abort.addProperty("type", "abort");
			abort.addProperty("convId", conversation);
			connection().send(abort);
		} catch (IOException | RuntimeException ignored) {
			// Nothing else to clean up.
		}
	}

	/** Ends the app session (and with it every NPC conversation still open). */
	public synchronized void shutdown() {
		if (connection != null) connection.endSession();
		connection = null;
		session = null;
	}

	private synchronized ExocortexConnection connection() throws IOException {
		if (connection == null) {
			try {
				connection = ExocortexConnection.open(session, this::onEvent, error -> dropConnection());
			} catch (IOException resumeFailed) {
				if (session == null) throw resumeFailed;
				session = null;
				connection = ExocortexConnection.open(null, this::onEvent, error -> dropConnection());
			}
			session = connection.session();
		}
		return connection;
	}

	private synchronized void dropConnection() {
		if (connection != null) {
			LOGGER.warn("NPC chat lost its Exocortex connection; reconnecting on the next message");
			connection.close();
		}
		connection = null;
	}

	private void onEvent(JsonObject event) {
		if (!"context_update".equals(string(event, "type"))) return;
		String conversation = string(event, "convId");
		if (conversation != null && event.get("contextTokens") instanceof JsonElement tokens && tokens.isJsonPrimitive()) {
			contextTokens.merge(conversation, tokens.getAsLong(), Math::max);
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

	private static String string(JsonObject object, String key) {
		JsonElement value = object.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
	}
}
