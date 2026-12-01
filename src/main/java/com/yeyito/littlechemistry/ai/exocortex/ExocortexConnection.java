package com.yeyito.littlechemistry.ai.exocortex;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * One app-API connection to the user's Exocortex daemon (docs/app-api.md): newline-delimited JSON over its Unix socket.
 * Answers are matched by {@code reqId}; every other event goes to the event listener.
 */
public final class ExocortexConnection implements AutoCloseable {
	public static final String APP_NAME = "little-chemistry";
	public static final int APP_API_VERSION = 1;
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/exocortex");

	private final SocketChannel channel;
	private final Map<String, CompletableFuture<JsonObject>> pending = new ConcurrentHashMap<>();
	private final AtomicLong nextRequest = new AtomicLong(1);
	private final Consumer<JsonObject> events;
	private final Consumer<Throwable> closed;
	private final Thread reader;
	private volatile boolean closing;
	private String session;

	private ExocortexConnection(SocketChannel channel, Consumer<JsonObject> events, Consumer<Throwable> closed) {
		this.channel = channel;
		this.events = events;
		this.closed = closed;
		this.reader = Thread.ofVirtual().name("Little Chemistry Exocortex reader").unstarted(this::readLoop);
	}

	/**
	 * Connects and declares this app. {@code session} resumes a previous session after a dropped connection (null for a
	 * new one). {@code closed} runs once if the connection ends unexpectedly.
	 */
	public static ExocortexConnection open(String session, Consumer<JsonObject> events, Consumer<Throwable> closed)
			throws IOException {
		Path socket = ExocortexLocator.socket();
		SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
		try {
			channel.connect(UnixDomainSocketAddress.of(socket));
		} catch (IOException error) {
			channel.close();
			throw new IOException("Exocortex is not running (no daemon at " + socket + "): " + error.getMessage(), error);
		}
		ExocortexConnection connection = new ExocortexConnection(channel, events, closed);
		connection.reader.start();
		JsonObject hello = new JsonObject();
		hello.addProperty("type", "client_capabilities");
		JsonObject app = new JsonObject();
		app.addProperty("name", APP_NAME);
		app.addProperty("version", "5");
		app.addProperty("reconnectGraceMs", 600_000);
		if (session != null) app.addProperty("session", session);
		hello.add("app", app);
		hello.add("capabilities", new com.google.gson.JsonArray());
		JsonObject welcome;
		try {
			welcome = connection.request(hello).get(10, TimeUnit.SECONDS);
		} catch (Exception error) {
			connection.close();
			throw new IOException("Exocortex did not answer the app handshake; update Exocortex (needs the app API)", error);
		}
		if (!"app_welcome".equals(string(welcome, "type"))) {
			connection.close();
			throw new IOException("Exocortex refused the app handshake: " + string(welcome, "message"));
		}
		int version = welcome.has("appApiVersion") ? welcome.get("appApiVersion").getAsInt() : -1;
		if (version != APP_API_VERSION) {
			connection.close();
			throw new IOException("Exocortex app API version " + version + " is not supported (need "
					+ APP_API_VERSION + "); update Little Chemistry or Exocortex");
		}
		connection.session = string(welcome, "session");
		return connection;
	}

	public String session() {
		return session;
	}

	/** Sends a command with a fresh reqId and completes with its first answer (an {@code error} answer included). */
	public CompletableFuture<JsonObject> request(JsonObject command) {
		String id = "lc-" + nextRequest.getAndIncrement();
		JsonObject copy = command.deepCopy();
		copy.addProperty("reqId", id);
		CompletableFuture<JsonObject> answer = new CompletableFuture<>();
		pending.put(id, answer);
		try {
			write(copy);
		} catch (IOException error) {
			pending.remove(id);
			answer.completeExceptionally(error);
		}
		return answer;
	}

	/** Sends a command that gets no answer (app_tool_result, abort). */
	public void send(JsonObject command) throws IOException {
		write(command);
	}

	private synchronized void write(JsonObject command) throws IOException {
		ByteBuffer bytes = ByteBuffer.wrap((command + "\n").getBytes(StandardCharsets.UTF_8));
		while (bytes.hasRemaining()) channel.write(bytes);
	}

	private void readLoop() {
		Throwable failure = null;
		try (var input = Channels.newInputStream(channel)) {
			ByteArrayOutputStream line = new ByteArrayOutputStream();
			byte[] buffer = new byte[64 * 1024];
			int read;
			while ((read = input.read(buffer)) >= 0) {
				for (int index = 0; index < read; index++) {
					if (buffer[index] == '\n') {
						dispatch(line.toString(StandardCharsets.UTF_8));
						line.reset();
					} else {
						line.write(buffer[index]);
					}
				}
			}
		} catch (IOException error) {
			failure = error;
		}
		IOException ended = new IOException("Exocortex connection closed", failure);
		List<CompletableFuture<JsonObject>> waiting = new ArrayList<>(pending.values());
		pending.clear();
		waiting.forEach(future -> future.completeExceptionally(ended));
		if (!closing && closed != null) closed.accept(ended);
	}

	private void dispatch(String line) {
		if (line.isBlank()) return;
		JsonObject message;
		try {
			JsonElement parsed = JsonParser.parseString(line);
			if (!parsed.isJsonObject()) return;
			message = parsed.getAsJsonObject();
		} catch (RuntimeException invalid) {
			LOGGER.warn("Ignoring invalid Exocortex line: {}", line.length() > 200 ? line.substring(0, 200) : line);
			return;
		}
		String requestId = string(message, "reqId");
		if (requestId != null) {
			CompletableFuture<JsonObject> answer = pending.remove(requestId);
			if (answer != null) {
				answer.complete(message);
				return;
			}
		}
		try {
			events.accept(message);
		} catch (RuntimeException error) {
			LOGGER.warn("Exocortex event handler failed for {}", string(message, "type"), error);
		}
	}

	@Override
	public void close() {
		closing = true;
		try {
			channel.close();
		} catch (IOException ignored) {
			// Closing a socket the daemon already closed.
		}
	}

	/** Ends this session's ephemeral conversations, then closes. */
	public void endSession() {
		try {
			JsonObject end = new JsonObject();
			end.addProperty("type", "end_app_session");
			request(end).get(5, TimeUnit.SECONDS);
		} catch (Exception ignored) {
			// The daemon ends the session after its grace anyway.
		}
		close();
	}

	static String string(JsonObject object, String key) {
		JsonElement value = object.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
	}

	/** Finds the daemon socket the way Exocortex documents: $EXOCORTEX_SOCKET, else `exocortexd socket`. */
	static final class ExocortexLocator {
		private static volatile Path cached;

		private ExocortexLocator() {
		}

		static Path socket() throws IOException {
			String configured = System.getenv("EXOCORTEX_SOCKET");
			if (configured != null && !configured.isBlank()) return Path.of(configured);
			String property = System.getProperty("littlechemistry.exocortexSocket");
			if (property != null && !property.isBlank()) return Path.of(property);
			Path known = cached;
			if (known != null && Files.exists(known)) return known;
			Path binary = daemonBinary();
			if (binary == null) {
				throw new IOException("Exocortex is not installed: exocortexd was not found on PATH or in ~/.local/bin");
			}
			Process process = new ProcessBuilder(binary.toString(), "socket").redirectErrorStream(true).start();
			String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
			try {
				if (!process.waitFor(Duration.ofSeconds(15).toMillis(), TimeUnit.MILLISECONDS)) {
					process.destroyForcibly();
					throw new IOException("`exocortexd socket` timed out");
				}
			} catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				throw new IOException("Interrupted while locating Exocortex", interrupted);
			}
			String last = output.replaceAll("\u001B\\][^\u0007\u001B]*(\u0007|\u001B\\\\)", "")
					.lines().reduce((first, second) -> second).orElse("").strip();
			if (process.exitValue() != 0 || last.isEmpty()) {
				throw new IOException("`exocortexd socket` failed: " + output);
			}
			cached = Path.of(last);
			return cached;
		}

		private static Path daemonBinary() {
			List<Path> candidates = new ArrayList<>();
			String path = System.getenv("PATH");
			if (path != null) {
				for (String entry : path.split(java.io.File.pathSeparator)) {
					if (!entry.isBlank()) candidates.add(Path.of(entry, "exocortexd"));
				}
			}
			String home = System.getProperty("user.home");
			candidates.add(Path.of(home, ".local", "bin", "exocortexd"));
			candidates.add(Path.of(home, ".bun", "bin", "exocortexd"));
			candidates.add(Path.of("/opt/homebrew/bin/exocortexd"));
			candidates.add(Path.of("/usr/local/bin/exocortexd"));
			for (Path candidate : candidates) {
				if (Files.isExecutable(candidate)) return candidate;
			}
			return null;
		}
	}
}
