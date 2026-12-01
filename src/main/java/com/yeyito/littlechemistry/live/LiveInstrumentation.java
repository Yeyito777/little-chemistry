package com.yeyito.littlechemistry.live;


import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Obtains JVM {@link Instrumentation} from inside an ordinary mod by attaching the bundled agent JAR through a short
 * child JVM. Every JDK Mojang ships for 26.x includes jdk.attach and java.instrument, so no launcher flags are needed.
 */
public final class LiveInstrumentation {
	/** Must equal {@code com.yeyito.littlechemistry.agent.LiveAgent.PROPERTY}; the agent is not on our class path. */
	static final String PROPERTY = "littlechemistry.live.instrumentation";
	private static final String AGENT_RESOURCE = "/littlechemistry/live-agent.jar";
	private static volatile Instrumentation instrumentation;
	private static volatile String failure;

	private LiveInstrumentation() {
	}

	/** Returns the instrumentation, attaching on first use; throws with a readable cause when the JVM refuses. */
	public static Instrumentation get() {
		Instrumentation current = instrumentation;
		if (current != null) return current;
		synchronized (LiveInstrumentation.class) {
			if (instrumentation != null) return instrumentation;
			if (failure != null) throw new IllegalStateException(failure);
			try {
				instrumentation = attach();
				LiveLog.LOGGER.info("Little Chemistry live hooks attached (retransform supported: {})",
						instrumentation.isRetransformClassesSupported());
				return instrumentation;
			} catch (Exception error) {
				failure = "Could not attach the live hook agent: " + error.getMessage();
				LiveLog.LOGGER.error(failure, error);
				throw new IllegalStateException(failure, error);
			}
		}
	}

	public static boolean available() {
		try {
			get();
			return true;
		} catch (IllegalStateException unavailable) {
			return false;
		}
	}

	private static Instrumentation attach() throws IOException, InterruptedException {
		Object published = System.getProperties().get(PROPERTY);
		if (published instanceof Instrumentation existing) return existing;
		Path agentJar = extractAgent();
		Path java = Path.of(System.getProperty("java.home"), "bin",
				System.getProperty("os.name", "").toLowerCase().contains("win") ? "java.exe" : "java");
		if (!Files.isExecutable(java)) throw new IOException("No java executable at " + java);
		Process process = new ProcessBuilder(List.of(java.toString(),
				"-Xshare:auto", "-XX:TieredStopAtLevel=1", "-XX:+UseSerialGC",
				"-cp", agentJar.toString(), "com.yeyito.littlechemistry.agent.Attacher",
				Long.toString(ProcessHandle.current().pid()), agentJar.toString()))
				.redirectErrorStream(true)
				.start();
		byte[] output;
		try (InputStream stream = process.getInputStream()) {
			output = stream.readAllBytes();
		}
		if (!process.waitFor(60, TimeUnit.SECONDS)) {
			process.destroyForcibly();
			throw new IOException("attach helper timed out");
		}
		if (process.exitValue() != 0) {
			throw new IOException("attach helper exited " + process.exitValue() + ": "
					+ new String(output, StandardCharsets.UTF_8).strip());
		}
		Object attached = System.getProperties().get(PROPERTY);
		if (attached instanceof Instrumentation result) return result;
		throw new IOException("agent loaded but did not publish Instrumentation");
	}

	private static Path extractAgent() throws IOException {
		try (InputStream input = LiveInstrumentation.class.getResourceAsStream(AGENT_RESOURCE)) {
			if (input == null) throw new IOException("Missing " + AGENT_RESOURCE + " in the mod JAR");
			Path directory = Files.createTempDirectory("little-chemistry-live");
			Path jar = directory.resolve("live-agent.jar");
			Files.copy(input, jar, StandardCopyOption.REPLACE_EXISTING);
			jar.toFile().deleteOnExit();
			directory.toFile().deleteOnExit();
			return jar;
		}
	}
}
