package com.yeyito.littlechemistry.ai.exocortex;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A job's conversation outlives the server that started it, as Exocortex's own conversations outlive its restarts:
 * suspending lets go without aborting, and a later process carries on from the journaled checkpoint.
 */
final class ExocortexAgentResumeTest {
	@TempDir
	Path directory;

	private ExocortexAgent agent(List<ExocortexAgent.Checkpoint> checkpoints, List<String> toolCalls) {
		return new ExocortexAgent(new ExocortexAgent.Options("Job", "system", directory, List.of(), new JsonArray(),
				ExocortexAgent.MODEL, "low", "saved"), (name, input) -> {
					toolCalls.add(name);
					return ExocortexAgent.ToolOutput.ok("{\"ok\":true}");
				}).checkpoints(checkpoints::add);
	}

	@Test
	void suspendingLeavesTheTurnRunningAndALaterProcessPicksUpTheResultItMissed() throws Exception {
		try (FakeExocortexDaemon daemon = new FakeExocortexDaemon(directory.resolve("d.sock"))) {
			List<ExocortexAgent.Checkpoint> checkpoints = new CopyOnWriteArrayList<>();
			ExocortexAgent first = agent(checkpoints, new CopyOnWriteArrayList<>());
			CompletableFuture<Throwable> outcome = CompletableFuture.supplyAsync(() -> {
				try {
					first.run("Invent something.", () -> false, "Continue.", 3);
					return null;
				} catch (Throwable failure) {
					return failure;
				}
			});
			FakeExocortexDaemon.await(() -> daemon.count("send_message") == 1, "the first prompt");

			// The conversation id is ours, journaled before the create; the prompt is journaled before it is sent.
			ExocortexAgent.Checkpoint beforeCreate = checkpoints.get(0);
			assertEquals(0, beforeCreate.startedAt());
			assertTrue(beforeCreate.conversationId().matches("\\d+-[a-z0-9]{6}"), beforeCreate.conversationId());
			ExocortexAgent.Checkpoint sent = checkpoints.get(checkpoints.size() - 1);
			assertEquals(beforeCreate.conversationId(), daemon.onlyConversationId());
			assertEquals("session-1", sent.session());
			assertTrue(sent.startedAt() > 0);
			assertEquals("Invent something.", sent.prompt());

			first.suspend();
			assertInstanceOf(ExocortexAgent.SuspendedException.class, outcome.get(10, TimeUnit.SECONDS));
			assertEquals(0, daemon.count("abort"), "suspending must not abort the turn");

			// The turn ends while no server is connected.
			daemon.finishTurn(sent.conversationId(), "Verified.");

			ExocortexAgent second = agent(new CopyOnWriteArrayList<>(), new CopyOnWriteArrayList<>());
			AtomicBoolean hookRan = new AtomicBoolean();
			ExocortexAgent.Result result = second.continueRun(sent, () -> hookRan.get(), "Continue.", 3,
					() -> hookRan.set(true));

			assertEquals("Verified.", result.finalText());
			assertEquals(1, daemon.conversation(sent.conversationId()).turns.size(), "the turn must not run twice");
			JsonObject reconnect = daemon.of("client_capabilities").get(1);
			assertEquals("session-1", reconnect.getAsJsonObject("app").get("session").getAsString());
			List<JsonObject> sends = daemon.of("send_message");
			assertEquals(sends.get(0).get("startedAt"), sends.get(1).get("startedAt"));
		}
	}

	@Test
	void aRestartedServerAnswersTheToolCallItsConversationWasWaitingOn() throws Exception {
		try (FakeExocortexDaemon daemon = new FakeExocortexDaemon(directory.resolve("d.sock"))) {
			List<ExocortexAgent.Checkpoint> checkpoints = new CopyOnWriteArrayList<>();
			ExocortexAgent first = agent(checkpoints, new CopyOnWriteArrayList<>());
			CompletableFuture<Throwable> outcome = CompletableFuture.supplyAsync(() -> {
				try {
					first.run("Invent something.", () -> false, "Continue.", 3);
					return null;
				} catch (Throwable failure) {
					return failure;
				}
			});
			FakeExocortexDaemon.await(() -> daemon.count("send_message") == 1, "the first prompt");
			first.suspend();
			outcome.get(10, TimeUnit.SECONDS);
			String convId = daemon.onlyConversationId();
			// While the server is down the model calls verify; the call waits for an owner.
			daemon.callTool(convId, "call-1", "verify");

			List<String> toolCalls = new CopyOnWriteArrayList<>();
			ExocortexAgent second = agent(new CopyOnWriteArrayList<>(), toolCalls);
			CompletableFuture<ExocortexAgent.Result> resumed = CompletableFuture.supplyAsync(() -> {
				try {
					return second.continueRun(checkpoints.get(checkpoints.size() - 1), () -> true, "Continue.", 3, null);
				} catch (Exception failure) {
					throw new RuntimeException(failure);
				}
			});
			FakeExocortexDaemon.await(() -> !daemon.conversation(convId).toolResults.isEmpty(), "the re-sent call's answer");
			assertEquals(List.of("verify"), toolCalls);
			daemon.finishTurn(convId, "Done after verify.");
			assertEquals("Done after verify.", resumed.get(10, TimeUnit.SECONDS).finalText());
		}
	}

	@Test
	void theDaemonRestartingMidTurnIsAReconnectWithTheSameSessionAndPrompt() throws Exception {
		try (FakeExocortexDaemon daemon = new FakeExocortexDaemon(directory.resolve("d.sock"))) {
			ExocortexAgent agent = agent(new CopyOnWriteArrayList<>(), new CopyOnWriteArrayList<>());
			CompletableFuture<ExocortexAgent.Result> run = CompletableFuture.supplyAsync(() -> {
				try {
					return agent.run("Invent something.", () -> true, "Continue.", 3);
				} catch (Exception failure) {
					throw new RuntimeException(failure);
				}
			});
			FakeExocortexDaemon.await(() -> daemon.count("send_message") == 1, "the first prompt");
			daemon.dropConnections();
			FakeExocortexDaemon.await(() -> daemon.count("send_message") == 2, "the resent prompt");
			String convId = daemon.onlyConversationId();
			daemon.finishTurn(convId, "Survived the restart.");

			assertEquals("Survived the restart.", run.get(15, TimeUnit.SECONDS).finalText());
			assertEquals(1, daemon.conversation(convId).turns.size());
			assertEquals("session-1", daemon.of("client_capabilities").get(1).getAsJsonObject("app")
					.get("session").getAsString());
			assertEquals(1, daemon.count("attach_app_conversation"), daemon.received.stream()
					.map(message -> message.get("type").getAsString()).toList().toString());
		}
	}

	@Test
	void aConversationThatNoLongerExistsIsReportedGoneSoTheJobCanStartOver() throws Exception {
		try (FakeExocortexDaemon daemon = new FakeExocortexDaemon(directory.resolve("d.sock"))) {
			ExocortexAgent agent = agent(new CopyOnWriteArrayList<>(), new CopyOnWriteArrayList<>());
			ExocortexAgent.Checkpoint lost = new ExocortexAgent.Checkpoint("1790000000000-abcdef", "session-9",
					1790000000123L, "Invent something.", 1);
			assertThrows(ExocortexAgent.ConversationGoneException.class,
					() -> agent.continueRun(lost, () -> true, "Continue.", 3, null));
		}
	}

	@Test
	void aJobStartingOverStopsTheTurnItLeavesBehind() throws Exception {
		try (FakeExocortexDaemon daemon = new FakeExocortexDaemon(directory.resolve("d.sock"))) {
			List<ExocortexAgent.Checkpoint> checkpoints = new CopyOnWriteArrayList<>();
			ExocortexAgent first = agent(checkpoints, new CopyOnWriteArrayList<>());
			CompletableFuture<Throwable> outcome = CompletableFuture.supplyAsync(() -> {
				try {
					first.run("Invent something.", () -> false, "Continue.", 3);
					return null;
				} catch (Throwable failure) {
					return failure;
				}
			});
			FakeExocortexDaemon.await(() -> daemon.count("send_message") == 1, "the first prompt");
			first.suspend();
			outcome.get(10, TimeUnit.SECONDS);
			ExocortexAgent.Checkpoint left = checkpoints.get(checkpoints.size() - 1);
			ExocortexAgent.abandon(left);
			FakeExocortexDaemon.await(() -> daemon.count("abort") == 1, "the abort");
			JsonObject abort = daemon.of("abort").get(0);
			assertEquals(left.conversationId(), abort.get("convId").getAsString());
			assertEquals("session-1", daemon.of("client_capabilities").get(1).getAsJsonObject("app")
					.get("session").getAsString());
		}
	}

	@Test
	void aTurnWhoseResultTheDaemonLostCountsAsEndedAndTheJobFollowsUp() throws Exception {
		try (FakeExocortexDaemon daemon = new FakeExocortexDaemon(directory.resolve("d.sock"))) {
			List<ExocortexAgent.Checkpoint> checkpoints = new CopyOnWriteArrayList<>();
			ExocortexAgent first = agent(checkpoints, new CopyOnWriteArrayList<>());
			CompletableFuture<Throwable> outcome = CompletableFuture.supplyAsync(() -> {
				try {
					first.run("Invent something.", () -> false, "Continue.", 3);
					return null;
				} catch (Throwable failure) {
					return failure;
				}
			});
			FakeExocortexDaemon.await(() -> daemon.count("send_message") == 1, "the first prompt");
			first.suspend();
			outcome.get(10, TimeUnit.SECONDS);
			String convId = daemon.onlyConversationId();
			daemon.finishTurn(convId, "first");
			FakeExocortexDaemon.Conversation conversation = daemon.conversation(convId);
			synchronized (daemon) {
				conversation.forgetResults = true;
				conversation.lastTurnResult = null;
			}
			daemon.answerAtOnce = true;
			daemon.answerText = "followed up";
			AtomicReference<Integer> sendsAtHook = new AtomicReference<>();
			AtomicBoolean done = new AtomicBoolean();
			ExocortexAgent second = agent(new CopyOnWriteArrayList<>(), new CopyOnWriteArrayList<>());
			ExocortexAgent.Result result = second.continueRun(checkpoints.get(checkpoints.size() - 1), () -> {
				boolean finished = done.get();
				done.set(true);
				return finished;
			}, "Continue.", 3, () -> sendsAtHook.set((int) daemon.count("send_message")));

			assertEquals("followed up", result.finalText());
			assertEquals(2, sendsAtHook.get());
			List<JsonObject> sends = daemon.of("send_message");
			assertEquals("Continue.", sends.get(2).get("text").getAsString());
			assertNotEquals(sends.get(0).get("startedAt"), sends.get(2).get("startedAt"));
		}
	}

	@Test
	void aPromptJournaledButNeverSentIsSentOnContinue() throws Exception {
		try (FakeExocortexDaemon daemon = new FakeExocortexDaemon(directory.resolve("d.sock"))) {
			daemon.answerAtOnce = true;
			ExocortexAgent creator = agent(new CopyOnWriteArrayList<>(), new CopyOnWriteArrayList<>());
			// A conversation exists (created before the stop) but its first prompt never went out.
			CompletableFuture.runAsync(() -> {
			});
			ExocortexConnection connection = ExocortexConnection.open(null, event -> {
			}, error -> {
			});
			JsonObject create = new JsonObject();
			create.addProperty("type", "new_conversation");
			create.addProperty("convId", "1790000000000-zzzzzz");
			connection.request(create).get(5, TimeUnit.SECONDS);
			String session = connection.session();
			connection.close();

			ExocortexAgent.Result result = creator.continueRun(new ExocortexAgent.Checkpoint("1790000000000-zzzzzz",
					session, 0, "Invent something.", 1), () -> true, "Continue.", 3, null);
			assertEquals("Done.", result.finalText());
			assertEquals("Invent something.", daemon.of("send_message").get(0).get("text").getAsString());
		}
	}
}
