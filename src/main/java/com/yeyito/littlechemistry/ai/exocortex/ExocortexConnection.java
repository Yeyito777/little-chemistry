package com.yeyito.littlechemistry.ai.exocortex;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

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
	static final long RECONNECT_GRACE_MILLIS = 30 * 60_000L;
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
		return open(APP_NAME, session, events, closed);
	}

	/**
	 * As above, declared as app {@code app}: each runtime host talks to Exocortex under its own app name, so its
	 * sessions, conversation folder and jobs stay apart from other hosts'. A session resumes only under its own app.
	 */
	public static ExocortexConnection open(String app, String session, Consumer<JsonObject> events,
			Consumer<Throwable> closed) throws IOException {
		if (app == null || !app.matches("[a-z0-9][a-z0-9_-]{0,63}")) throw new IOException("Invalid Exocortex app name " + app);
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
		JsonObject declared = new JsonObject();
		declared.addProperty("name", app);
		declared.addProperty("version", "5");
		// A restarting server reconnects with the session of each job it journaled (GenerationJob): while it is away,
		// the model's calls to our tools wait this long for it (up to each tool's own timeout) instead of failing.
		declared.addProperty("reconnectGraceMs", RECONNECT_GRACE_MILLIS);
		if (session != null) declared.addProperty("session", session);
		hello.add("app", declared);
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
		/** A test's fake daemon; wins over the environment. */
		static volatile Path testSocket;

		private ExocortexLocator() {
		}

		static Path socket() throws IOException {
			if (testSocket != null) return testSocket;
			String configured = System.getenv("EXOCORTEX_SOCKET");
			if (configured != null && !configured.isBlank()) return Path.of(configured);
			String property = System.getProperty("littlechemistry.exocortexSocket");
			if (property != null && !property.isBlank()) return Path.of(property);
			Path known = cached;
			if (known != null && Files.exists(known)) return known;
			Path remembered = rememberedSocket();
			Path binary = daemonBinary();
			if (binary == null) {
				if (remembered != null) return remembered;
				throw new IOException("Exocortex is not installed: exocortexd was not found on PATH or in ~/.local/bin");
			}
			try {
				cached = askDaemon(binary);
				remember(cached);
				return cached;
			} catch (IOException failure) {
				if (remembered != null) return remembered;
				throw failure;
			}
		}

		/**
		 * Runs `exocortexd socket`. A game launched from a desktop launcher (macOS Finder/Dock in particular) has a minimal
		 * PATH and macOS's bash 3.2, so the wrapper script runs under the newest bash available with the usual user
		 * tool directories on PATH.
		 */
		private static Path askDaemon(Path binary) throws IOException {
			String home = System.getProperty("user.home");
			List<String> command = new ArrayList<>();
			for (String bash : List.of("/opt/homebrew/bin/bash", "/usr/local/bin/bash", "/usr/bin/bash", "/bin/bash")) {
				if (Files.isExecutable(Path.of(bash))) {
					command.add(bash);
					break;
				}
			}
			command.add(binary.toString());
			command.add("socket");
			ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
			String path = builder.environment().getOrDefault("PATH", "/usr/bin:/bin");
			builder.environment().put("PATH", String.join(java.io.File.pathSeparator, home + "/.local/bin",
					home + "/.bun/bin", "/opt/homebrew/bin", "/usr/local/bin", path));
			Process process = builder.start();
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
			if (process.exitValue() != 0 || last.isEmpty() || !last.startsWith("/")) {
				throw new IOException("`exocortexd socket` failed: " + output);
			}
			return Path.of(last);
		}

		private static Path rememberFile() {
			return RuntimeStorage.userConfigDir().resolve("exocortex-socket.txt");
		}

		private static Path rememberedSocket() {
			try {
				Path file = rememberFile();
				if (!Files.isRegularFile(file)) return null;
				Path socket = Path.of(Files.readString(file, StandardCharsets.UTF_8).strip());
				return Files.exists(socket) ? socket : null;
			} catch (IOException | RuntimeException unreadable) {
				return null;
			}
		}

		private static void remember(Path socket) {
			try {
				Files.createDirectories(rememberFile().getParent());
				Files.writeString(rememberFile(), socket.toString() + "\n", StandardCharsets.UTF_8);
			} catch (IOException ignored) {
				// Only a cache for launchers whose environment cannot run the wrapper.
			}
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
