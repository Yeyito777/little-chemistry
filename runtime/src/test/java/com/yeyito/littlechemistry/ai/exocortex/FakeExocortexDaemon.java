package com.yeyito.littlechemistry.ai.exocortex;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * A small Exocortex daemon for tests, following docs/app-api.md "Sessions, reconnecting and restarts": sessions by
 * token, saved conversations that outlive connections, turns identified by {@code startedAt} (a resend never starts a
 * second turn; it is answered with the turn's result, now or when it ends), the owner's unanswered tool calls re-sent
 * when it comes back, and connections the test can drop (a server stop, a daemon restart).
 */
final class FakeExocortexDaemon implements AutoCloseable {
	final List<JsonObject> received = new CopyOnWriteArrayList<>();
	private final ServerSocketChannel server;
	private final List<Client> clients = new CopyOnWriteArrayList<>();
	private final Map<String, Conversation> conversations = new LinkedHashMap<>();
	private int nextSession = 1;
	/** When false, a new turn stays running until {@link #finishTurn}. */
	volatile boolean answerAtOnce;
	volatile String answerText = "Done.";

	static final class Conversation {
		final String id;
		String ownerSession;
		final Map<Long, JsonObject> results = new LinkedHashMap<>();
		final List<Long> turns = new ArrayList<>();
		/** reqId waiting on a running turn, with the connection that asked. */
		final Map<Long, List<Waiter>> waiters = new LinkedHashMap<>();
		JsonObject lastTurnResult;
		/** Tool calls the owner has not answered: callId -> call. */
		final Map<String, JsonObject> pendingCalls = new LinkedHashMap<>();
		final List<JsonObject> toolResults = new ArrayList<>();
		boolean forgetResults;

		Conversation(String id) {
			this.id = id;
		}
	}

	private record Waiter(Client client, String reqId) {
	}

	private final class Client {
		final SocketChannel channel;
		String session;

		Client(SocketChannel channel) {
			this.channel = channel;
		}

		synchronized void send(JsonObject message) {
			try {
				ByteBuffer bytes = ByteBuffer.wrap((message + "\n").getBytes(StandardCharsets.UTF_8));
				while (bytes.hasRemaining()) channel.write(bytes);
			} catch (IOException closed) {
				// The client went away; it gets what it missed when it reconnects.
			}
		}
	}

	FakeExocortexDaemon(Path socket) throws IOException {
		server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
		server.bind(UnixDomainSocketAddress.of(socket));
		ExocortexConnection.ExocortexLocator.testSocket = socket;
		Thread.ofVirtual().start(this::acceptLoop);
	}

	private void acceptLoop() {
		while (server.isOpen()) {
			try {
				SocketChannel channel = server.accept();
				Client client = new Client(channel);
				clients.add(client);
				Thread.ofVirtual().start(() -> serve(client));
			} catch (IOException closed) {
				return;
			}
		}
	}

	private void serve(Client client) {
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(
				Channels.newInputStream(client.channel), StandardCharsets.UTF_8))) {
			String line;
			while ((line = reader.readLine()) != null) {
				JsonObject message = JsonParser.parseString(line).getAsJsonObject();
				received.add(message);
				synchronized (this) {
					handle(client, message);
				}
			}
		} catch (IOException closed) {
			// Dropped by the test or by the client.
		} finally {
			clients.remove(client);
		}
	}

	private void handle(Client client, JsonObject message) {
		String type = message.get("type").getAsString();
		String reqId = message.has("reqId") ? message.get("reqId").getAsString() : null;
		switch (type) {
			case "client_capabilities" -> {
				JsonObject app = message.getAsJsonObject("app");
				boolean resumed = app.has("session");
				client.session = resumed ? app.get("session").getAsString() : "session-" + nextSession++;
				JsonObject welcome = answer("app_welcome", reqId);
				welcome.addProperty("appApiVersion", ExocortexConnection.APP_API_VERSION);
				welcome.addProperty("session", client.session);
				welcome.addProperty("resumed", resumed);
				client.send(welcome);
				for (Conversation conversation : conversations.values()) {
					if (client.session.equals(conversation.ownerSession)) resendCalls(client, conversation);
				}
			}
			case "new_conversation" -> {
				String id = message.has("convId") ? message.get("convId").getAsString() : "conv-" + conversations.size();
				if (conversations.containsKey(id)) {
					client.send(error(reqId, "Conversation " + id + " already exists"));
					return;
				}
				Conversation conversation = new Conversation(id);
				conversation.ownerSession = client.session;
				conversations.put(id, conversation);
				JsonObject created = answer("conversation_created", reqId);
				created.addProperty("convId", id);
				client.send(created);
			}
			case "attach_app_conversation" -> {
				Conversation conversation = conversations.get(message.get("convId").getAsString());
				if (conversation == null) {
					client.send(error(reqId, "Conversation " + message.get("convId").getAsString() + " not found"));
					return;
				}
				conversation.ownerSession = client.session;
				JsonObject attached = answer("app_conversation_attached", reqId);
				JsonObject info = new JsonObject();
				info.addProperty("streaming", conversation.turns.stream().anyMatch(turn -> !conversation.results.containsKey(turn)));
				attached.add("conversation", info);
				if (conversation.lastTurnResult != null) attached.add("lastTurnResult", conversation.lastTurnResult);
				client.send(attached);
				resendCalls(client, conversation);
			}
			case "send_message" -> {
				Conversation conversation = conversations.get(message.get("convId").getAsString());
				long startedAt = message.get("startedAt").getAsLong();
				if (conversation.turns.contains(startedAt)) {
					JsonObject result = conversation.results.get(startedAt);
					long latest = conversation.turns.get(conversation.turns.size() - 1);
					if (result != null && latest == startedAt && !conversation.forgetResults) {
						client.send(withReq(result, reqId));
					} else if (result == null) {
						conversation.waiters.computeIfAbsent(startedAt, ignored -> new ArrayList<>())
								.add(new Waiter(client, reqId));
					} else {
						client.send(error(reqId, "That prompt was sent before and its turn's result is no longer known"));
					}
					return;
				}
				conversation.turns.add(startedAt);
				conversation.waiters.computeIfAbsent(startedAt, ignored -> new ArrayList<>()).add(new Waiter(client, reqId));
				if (answerAtOnce) finish(conversation, startedAt, answerText);
			}
			case "app_tool_result" -> {
				Conversation conversation = conversations.get(message.get("convId").getAsString());
				if (conversation.pendingCalls.remove(message.get("callId").getAsString()) != null) {
					conversation.toolResults.add(message);
				}
			}
			default -> {
				if (reqId != null) client.send(answer("ok", reqId));
			}
		}
	}

	private void resendCalls(Client client, Conversation conversation) {
		for (JsonObject call : conversation.pendingCalls.values()) client.send(call);
	}

	/** Ends the conversation's running turn, wherever its owner is (even while it is away). */
	synchronized void finishTurn(String convId, String text) {
		Conversation conversation = conversations.get(convId);
		long running = conversation.turns.get(conversation.turns.size() - 1);
		finish(conversation, running, text);
	}

	private void finish(Conversation conversation, long startedAt, String text) {
		JsonObject result = new JsonObject();
		result.addProperty("type", "turn_result");
		result.addProperty("convId", conversation.id);
		result.addProperty("turnId", String.valueOf(startedAt));
		result.addProperty("text", text);
		result.addProperty("stopReason", "end_turn");
		conversation.results.put(startedAt, result);
		conversation.lastTurnResult = result;
		List<Waiter> waiting = conversation.waiters.remove(startedAt);
		if (waiting != null) {
			for (Waiter waiter : waiting) {
				if (clients.contains(waiter.client())) waiter.client().send(withReq(result, waiter.reqId()));
			}
		}
	}

	/** The model calls an app tool: sent to the owner now if connected, and again whenever an owner comes back. */
	synchronized void callTool(String convId, String callId, String name) {
		Conversation conversation = conversations.get(convId);
		JsonObject call = new JsonObject();
		call.addProperty("type", "app_tool_call");
		call.addProperty("convId", convId);
		call.addProperty("callId", callId);
		call.addProperty("name", name);
		call.add("input", new JsonObject());
		conversation.pendingCalls.put(callId, call);
		for (Client client : clients) {
			if (client.session != null && client.session.equals(conversation.ownerSession)) client.send(call);
		}
	}

	/** Closes every client connection (the server stopping, or the daemon restarting). */
	void dropConnections() throws IOException {
		for (Client client : List.copyOf(clients)) client.channel.close();
	}

	synchronized Conversation conversation(String id) {
		return conversations.get(id);
	}

	synchronized String onlyConversationId() {
		return conversations.keySet().iterator().next();
	}

	synchronized void forget(String convId) {
		conversations.remove(convId);
	}

	long count(String type) {
		return received.stream().filter(message -> type.equals(message.get("type").getAsString())).count();
	}

	List<JsonObject> of(String type) {
		return received.stream().filter(message -> type.equals(message.get("type").getAsString())).toList();
	}

	static void await(BooleanSupplier condition, String what) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
		while (!condition.getAsBoolean()) {
			if (System.nanoTime() > deadline) throw new AssertionError("Timed out waiting for " + what);
			Thread.sleep(20);
		}
	}

	private static JsonObject answer(String type, String reqId) {
		JsonObject answer = new JsonObject();
		answer.addProperty("type", type);
		if (reqId != null) answer.addProperty("reqId", reqId);
		return answer;
	}

	private static JsonObject error(String reqId, String text) {
		JsonObject error = answer("error", reqId);
		error.addProperty("message", text);
		return error;
	}

	private static JsonObject withReq(JsonObject result, String reqId) {
		JsonObject copy = result.deepCopy();
		if (reqId != null) copy.addProperty("reqId", reqId);
		return copy;
	}

	@Override
	public void close() throws IOException {
		ExocortexConnection.ExocortexLocator.testSocket = null;
		server.close();
		dropConnections();
	}
}
