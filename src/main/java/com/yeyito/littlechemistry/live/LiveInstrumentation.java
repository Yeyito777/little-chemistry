package com.yeyito.littlechemistry.live;


import java.io.IOException;
import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Obtains JVM {@link Instrumentation} from inside an ordinary mod by loading the bundled agent JAR into this JVM.
 *
 * <p>Mojang's bundled runtime has the {@code jdk.attach} module, so a short child JVM of that runtime attaches the
 * agent. Launchers that run the game on a minimal JRE (the Modrinth app ships one) lack {@code jdk.attach}; then the
 * agent is loaded through HotSpot's attach socket directly (Linux and macOS, no module needed) or through another
 * installed Java that has the module (the official launcher's runtimes, JDKs in the usual places).</p>
 */
public final class LiveInstrumentation {
	/** Must equal {@code com.yeyito.littlechemistry.agent.LiveAgent.PROPERTY}; the agent is not on our class path. */
	static final String PROPERTY = "littlechemistry.live.instrumentation";
	private static final String AGENT_RESOURCE = "/littlechemistry/live-agent.jar";
	/** Prefix of every attach failure, so failure triage can tell "this machine cannot hook" from a source bug. */
	public static final String FAILURE_PREFIX = "Could not attach the live hook agent";
	private static final int MAX_OTHER_JAVAS = 6;
	private static volatile Instrumentation instrumentation;
	private static volatile String failure;

	private LiveInstrumentation() {
	}

	/** Thrown when this JVM cannot load the hook agent: an environment fault no generated source can fix. */
	public static final class UnavailableException extends IllegalStateException {
		UnavailableException(String message, Throwable cause) {
			super(message, cause);
		}
	}

	/** Returns the instrumentation, attaching on first use; throws with a readable cause when the JVM refuses. */
	public static Instrumentation get() {
		Instrumentation current = instrumentation;
		if (current != null) return current;
		synchronized (LiveInstrumentation.class) {
			if (instrumentation != null) return instrumentation;
			if (failure != null) throw new UnavailableException(failure, null);
			try {
				instrumentation = attach();
				LiveLog.LOGGER.info("Little Chemistry live hooks attached (retransform supported: {})",
						instrumentation.isRetransformClassesSupported());
				return instrumentation;
			} catch (Exception error) {
				failure = FAILURE_PREFIX + ": " + error.getMessage();
				LiveLog.LOGGER.error(failure, error);
				throw new UnavailableException(failure, error);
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

	/** The attach failure of this process, or null when hooks attached or were not needed yet. */
	public static String failure() {
		return failure;
	}

	private static Instrumentation attach() throws IOException, InterruptedException {
		Object published = System.getProperties().get(PROPERTY);
		if (published instanceof Instrumentation existing) return existing;
		Path agentJar = extractAgent();
		List<String> attempts = new ArrayList<>();
		Path ownJava = javaExecutable(Path.of(System.getProperty("java.home")));
		if (ownJava != null && hasAttachModule(ownJava) != Boolean.FALSE) {
			Instrumentation attached = tryChild(ownJava, agentJar, attempts);
			if (attached != null) return attached;
		} else {
			attempts.add("this game's Java (" + System.getProperty("java.home") + ") has no jdk.attach module");
		}
		if (!isWindows()) {
			try {
				Instrumentation attached = attachThroughSocket(agentJar);
				if (attached != null) return attached;
				attempts.add("the attach socket loaded the agent but it did not publish Instrumentation");
			} catch (IOException | RuntimeException socketFailure) {
				attempts.add("attach socket: " + socketFailure.getMessage());
			}
		}
		int tried = 0;
		for (Path other : otherJavas()) {
			if (other.equals(ownJava) || hasAttachModule(other) != Boolean.TRUE) continue;
			if (++tried > MAX_OTHER_JAVAS) break;
			Instrumentation attached = tryChild(other, agentJar, attempts);
			if (attached != null) {
				LiveLog.LOGGER.info("Attached the live hook agent with {}", other);
				return attached;
			}
		}
		if (tried == 0) attempts.add("no other installed Java with jdk.attach was found");
		throw new IOException(String.join("; ", attempts)
				+ ". Run the game on a full Java runtime (Mojang's bundled runtime or a JDK 25) to enable live hooks");
	}

	private static Instrumentation tryChild(Path java, Path agentJar, List<String> attempts)
			throws InterruptedException {
		try {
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
				attempts.add(java + ": attach helper timed out");
				return null;
			}
			if (process.exitValue() != 0) {
				String text = new String(output, StandardCharsets.UTF_8).strip();
				int newline = text.indexOf('\n');
				attempts.add(java + ": attach helper exited " + process.exitValue() + ": "
						+ (newline < 0 ? text : text.substring(0, newline)).strip());
				return null;
			}
		} catch (IOException error) {
			attempts.add(java + ": " + error.getMessage());
			return null;
		}
		Object attached = System.getProperties().get(PROPERTY);
		if (attached instanceof Instrumentation result) return result;
		attempts.add(java + ": agent loaded but did not publish Instrumentation");
		return null;
	}

	/**
	 * Loads the agent through HotSpot's attach listener the way {@code jdk.attach} does on Linux and macOS: create the
	 * {@code .attach_pid} trigger file, send SIGQUIT, then send {@code load instrument} over the listener's Unix socket.
	 * Needs only java.base, so it works on minimal JREs. Skipped when the JVM does not handle SIGQUIT (-Xrs), where the
	 * signal would end the process.
	 */
	static Instrumentation attachThroughSocket(Path agentJar) throws IOException, InterruptedException {
		List<String> flags = jvmFlags();
		for (String flag : flags) {
			if (flag.equals("-Xrs") || flag.contains("ReduceSignalUsage") || flag.contains("+DisableAttachMechanism")) {
				throw new IOException("the JVM runs with " + flag);
			}
		}
		long pid = ProcessHandle.current().pid();
		Path temp = isMac() ? Path.of(System.getProperty("java.io.tmpdir")) : Path.of("/tmp");
		Path socket = temp.resolve(".java_pid" + pid);
		if (!Files.exists(socket)) {
			Path trigger = Path.of(System.getProperty("user.dir")).resolve(".attach_pid" + pid);
			try {
				Files.createFile(trigger);
			} catch (IOException cwdNotWritable) {
				trigger = temp.resolve(".attach_pid" + pid);
				Files.deleteIfExists(trigger);
				Files.createFile(trigger);
			}
			try {
				Process kill = new ProcessBuilder("kill", "-QUIT", Long.toString(pid)).redirectErrorStream(true).start();
				kill.getInputStream().readAllBytes();
				if (!kill.waitFor(10, TimeUnit.SECONDS) || kill.exitValue() != 0) {
					throw new IOException("could not signal the JVM's attach listener");
				}
				long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
				while (!Files.exists(socket) && System.nanoTime() < deadline) Thread.sleep(20);
			} finally {
				Files.deleteIfExists(trigger);
			}
			if (!Files.exists(socket)) throw new IOException("the JVM's attach listener did not start");
		}
		String arguments = agentJar.toString();
		try (SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX)) {
			channel.connect(UnixDomainSocketAddress.of(socket));
			// Protocol 1: version, command, then exactly three arguments, each NUL-terminated.
			byte[] request = ("1\0load\0instrument\0false\0" + arguments + "\0").getBytes(StandardCharsets.UTF_8);
			ByteBuffer out = ByteBuffer.wrap(request);
			while (out.hasRemaining()) channel.write(out);
			ByteBuffer in = ByteBuffer.allocate(4096);
			StringBuilder reply = new StringBuilder();
			while (channel.read(in) >= 0) {
				in.flip();
				reply.append(StandardCharsets.UTF_8.decode(in));
				in.clear();
			}
			String text = reply.toString().strip();
			if (!text.startsWith("0")) throw new IOException("attach listener refused: " + text.replace('\n', ' '));
			// "0\nreturn code: N" on recent JVMs; a non-zero N means agentmain failed.
			int code = text.indexOf("return code:");
			if (code >= 0 && !text.substring(code + "return code:".length()).strip().startsWith("0")) {
				throw new IOException("agent load failed: " + text.replace('\n', ' '));
			}
		}
		Object attached = System.getProperties().get(PROPERTY);
		return attached instanceof Instrumentation result ? result : null;
	}

	private static List<String> jvmFlags() {
		try {
			return java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments();
		} catch (LinkageError | RuntimeException noManagement) {
			return ProcessHandle.current().info().arguments().map(List::of).orElse(List.of());
		}
	}

	/**
	 * TRUE when the runtime's {@code release} file lists jdk.attach, FALSE when it lists modules without it, null when
	 * it cannot tell (no release file).
	 */
	static Boolean hasAttachModule(Path java) {
		Path bin = java.getParent();
		Path home = bin == null ? null : bin.getParent();
		if (home == null) return null;
		Path release = home.resolve("release");
		try {
			if (!Files.isRegularFile(release)) return null;
			for (String line : Files.readAllLines(release, StandardCharsets.ISO_8859_1)) {
				if (line.startsWith("MODULES=")) return line.contains("jdk.attach");
			}
			return null;
		} catch (IOException | RuntimeException unreadable) {
			return null;
		}
	}

	/** Java executables installed elsewhere on this machine, most likely to work first. */
	static List<Path> otherJavas() {
		Set<Path> homes = new LinkedHashSet<>();
		String javaHome = System.getenv("JAVA_HOME");
		if (javaHome != null && !javaHome.isBlank()) homes.add(Path.of(javaHome));
		String path = System.getenv("PATH");
		if (path != null) {
			for (String entry : path.split(java.io.File.pathSeparator)) {
				if (entry.isBlank()) continue;
				try {
					Path java = Path.of(entry).resolve(isWindows() ? "java.exe" : "java");
					if (Files.isExecutable(java)) {
						Path real = java.toRealPath();
						if (real.getParent() != null && real.getParent().getParent() != null) {
							homes.add(real.getParent().getParent());
						}
					}
				} catch (IOException | RuntimeException ignored) {
					// Not a usable PATH entry.
				}
			}
		}
		String home = System.getProperty("user.home", "");
		List<Path> roots = new ArrayList<>();
		if (isWindows()) {
			String appData = System.getenv("APPDATA");
			String localAppData = System.getenv("LOCALAPPDATA");
			if (appData != null) roots.add(Path.of(appData, ".minecraft", "runtime"));
			if (localAppData != null) {
				roots.add(Path.of(localAppData, "Packages", "Microsoft.4297127D64EC6_8wekyb3d8bbwe", "LocalCache",
						"Local", "runtime"));
			}
			for (String programs : new String[] {System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)")}) {
				if (programs == null) continue;
				roots.add(Path.of(programs, "Minecraft Launcher", "runtime"));
				for (String vendor : new String[] {"Java", "Eclipse Adoptium", "Microsoft", "Zulu", "Amazon Corretto",
						"BellSoft", "Semeru"}) {
					roots.add(Path.of(programs, vendor));
				}
			}
		} else if (isMac()) {
			roots.add(Path.of(home, "Library", "Application Support", "minecraft", "runtime"));
			roots.add(Path.of("/Library/Java/JavaVirtualMachines"));
			roots.add(Path.of(home, "Library", "Java", "JavaVirtualMachines"));
		} else {
			roots.add(Path.of(home, ".minecraft", "runtime"));
			roots.add(Path.of("/usr/lib/jvm"));
			roots.add(Path.of(home, ".sdkman", "candidates", "java"));
		}
		for (Path root : roots) collectHomes(root, 0, homes);
		List<Path> javas = new ArrayList<>();
		for (Path candidate : homes) {
			Path java = javaExecutable(candidate);
			if (java != null && !javas.contains(java)) javas.add(java);
		}
		return javas;
	}

	/** Finds runtime homes (directories with bin/java and a release file) up to five levels below a root. */
	private static void collectHomes(Path directory, int depth, Set<Path> homes) {
		if (depth > 5 || homes.size() > 64 || !Files.isDirectory(directory)) return;
		if (javaExecutable(directory) != null) {
			homes.add(directory);
			return;
		}
		Path macHome = directory.resolve("Contents").resolve("Home");
		if (javaExecutable(macHome) != null) {
			homes.add(macHome);
			return;
		}
		try (DirectoryStream<Path> children = Files.newDirectoryStream(directory)) {
			for (Path child : children) {
				if (Files.isDirectory(child)) collectHomes(child, depth + 1, homes);
			}
		} catch (IOException | RuntimeException unreadable) {
			// Skip directories we cannot list.
		}
	}

	private static Path javaExecutable(Path home) {
		Path java = home.resolve("bin").resolve(isWindows() ? "java.exe" : "java");
		return Files.isRegularFile(java) ? java : null;
	}

	private static boolean isWindows() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
	}

	private static boolean isMac() {
		String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		return os.contains("mac") || os.contains("darwin");
	}

	static Path extractAgent() throws IOException {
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
