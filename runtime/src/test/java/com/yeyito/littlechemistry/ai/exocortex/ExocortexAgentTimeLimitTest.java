package com.yeyito.littlechemistry.ai.exocortex;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A fake Exocortex daemon whose model turn never ends: the job's time limit must abort it and fail the run. */
final class ExocortexAgentTimeLimitTest {
	@TempDir
	Path directory;

	@AfterEach
	void forgetFakeDaemon() {
		ExocortexConnection.ExocortexLocator.testSocket = null;
	}

	@Test
	void aTurnPastTheTimeLimitIsAbortedAndFailsTheRun() throws Exception {
		Path socket = directory.resolve("fake.sock");
		List<String> received = new CopyOnWriteArrayList<>();
		ServerSocketChannel server = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
		server.bind(UnixDomainSocketAddress.of(socket));
		Thread daemon = Thread.ofVirtual().start(() -> serve(server, received));
		ExocortexConnection.ExocortexLocator.testSocket = socket;
		try {
			ExocortexAgent agent = new ExocortexAgent(new ExocortexAgent.Options("Hung job", "system", directory,
					List.of(), new JsonArray(), ExocortexAgent.MODEL, "low", "saved"),
					(name, input) -> ExocortexAgent.ToolOutput.ok("")).timeLimit(Duration.ofSeconds(2));
			long start = System.nanoTime();

			ExocortexAgent.TimeLimitException failure = assertThrows(ExocortexAgent.TimeLimitException.class,
					() -> agent.run("Make something.", () -> false, "Continue.", 3));

			long seconds = (System.nanoTime() - start) / 1_000_000_000L;
			assertTrue(seconds >= 2 && seconds <= 6, seconds + " s");
			assertEquals("it ran past the 2-second time limit and was stopped", failure.getMessage());
			Thread.sleep(200);
			assertTrue(received.contains("abort"), received.toString());
		} finally {
			server.close();
			daemon.interrupt();
		}
	}

	@Test
	void theJobTimeLimitIsThirtyMinutesUnlessConfigured() {
		String previous = System.getProperty(ExocortexAgent.TIME_LIMIT_PROPERTY);
		try {
			System.clearProperty(ExocortexAgent.TIME_LIMIT_PROPERTY);
			assertEquals(Duration.ofMinutes(30), ExocortexAgent.jobTimeLimit());
			System.setProperty(ExocortexAgent.TIME_LIMIT_PROPERTY, "45");
			assertEquals(Duration.ofMinutes(45), ExocortexAgent.jobTimeLimit());
			System.setProperty(ExocortexAgent.TIME_LIMIT_PROPERTY, "0");
			assertNull(ExocortexAgent.jobTimeLimit());
			assertEquals("it ran past the 30-minute time limit and was stopped",
					new ExocortexAgent.TimeLimitException(Duration.ofMinutes(30)).getMessage());
		} finally {
			if (previous == null) System.clearProperty(ExocortexAgent.TIME_LIMIT_PROPERTY);
			else System.setProperty(ExocortexAgent.TIME_LIMIT_PROPERTY, previous);
		}
	}

	/** Welcomes the app, creates the conversation, and never answers send_message. */
	private static void serve(ServerSocketChannel server, List<String> received) {
		try (SocketChannel client = server.accept();
				BufferedReader reader = new BufferedReader(new InputStreamReader(
						Channels.newInputStream(client), StandardCharsets.UTF_8))) {
			String line;
			while ((line = reader.readLine()) != null) {
				JsonObject message = JsonParser.parseString(line).getAsJsonObject();
				String type = message.get("type").getAsString();
				received.add(type);
				JsonObject answer = new JsonObject();
				switch (type) {
					case "client_capabilities" -> {
						answer.addProperty("type", "app_welcome");
						answer.addProperty("appApiVersion", ExocortexConnection.APP_API_VERSION);
						answer.addProperty("session", "fake-session");
					}
					case "new_conversation" -> {
						answer.addProperty("type", "conversation_created");
						answer.addProperty("convId", "fake-conversation");
					}
					default -> {
						continue;
					}
				}
				answer.addProperty("reqId", message.get("reqId").getAsString());
				ByteBuffer bytes = ByteBuffer.wrap((answer + "\n").getBytes(StandardCharsets.UTF_8));
				while (bytes.hasRemaining()) client.write(bytes);
			}
		} catch (Exception closed) {
			// The test closed the server.
		}
	}
}
