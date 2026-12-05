package com.yeyito.littlechemistry.behavior;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Class files of compiled behaviors on disk, so a client does not recompile an unchanged behavior on every join (300
 * live features took a minute or more of compiling before any of them ran). An entry is keyed by the source and an
 * environment string naming everything the bytes were compiled against (game, mod set and versions, Java); any change
 * there is a new key. An entry that cannot be read or linked is deleted and compiled again.
 */
public final class CompiledBehaviorCache {
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/compiler");
	private static final int MAGIC = 0x4C434243;
	/** Bumped when the entry layout or the compiler options change. */
	private static final int FORMAT = 1;
	private static final String SUFFIX = ".lcbc";

	private final Path directory;
	private final String environment;

	public CompiledBehaviorCache(Path directory, String environment) {
		this.directory = directory;
		this.environment = environment;
	}

	/** Loads the cached classes of {@code source}, or compiles and caches them. Throws like a failed compile. */
	public DynamicBehaviorCompiler.Compiled compile(String source) {
		DynamicBehaviorCompiler.Compiled cached = load(source);
		if (cached != null) return cached;
		DynamicBehaviorCompiler.Compiled compiled = DynamicBehaviorCompiler.compile(source);
		store(source, compiled.classFiles());
		return compiled;
	}

	/** The cached classes of {@code source}, or null when there are none usable. */
	public DynamicBehaviorCompiler.Compiled load(String source) {
		Path entry = entry(source);
		if (!Files.isRegularFile(entry)) return null;
		try {
			Map<String, byte[]> classFiles = read(Files.readAllBytes(entry), key(source));
			DynamicBehaviorCompiler.Compiled compiled = DynamicBehaviorCompiler.load(source, classFiles);
			touch(entry);
			return compiled;
		} catch (IOException | RuntimeException | LinkageError unusable) {
			LOGGER.warn("Discarding cached behavior classes {}: {}", entry.getFileName(), unusable.toString());
			try {
				Files.deleteIfExists(entry);
			} catch (IOException ignored) {
				// The next store replaces it.
			}
			return null;
		}
	}

	/** Caches the class files {@link DynamicBehaviorCompiler#compile} emitted for {@code source}; failures are only logged. */
	public void store(String source, Map<String, byte[]> classFiles) {
		Path entry = entry(source);
		try {
			Files.createDirectories(directory);
			Path temporary = Files.createTempFile(directory, "entry", ".tmp");
			try {
				Files.write(temporary, write(key(source), classFiles));
				Files.move(temporary, entry, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			} finally {
				Files.deleteIfExists(temporary);
			}
		} catch (IOException | RuntimeException error) {
			LOGGER.warn("Could not cache compiled behavior classes: {}", error.toString());
		}
	}

	/** Deletes entries not used for {@code unused}; entries are touched whenever they are loaded. */
	public void prune(Duration unused) {
		if (!Files.isDirectory(directory)) return;
		Instant cutoff = Instant.now().minus(unused);
		try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
			for (Path entry : entries) {
				String name = entry.getFileName().toString();
				if (!name.endsWith(SUFFIX) && !name.endsWith(".tmp")) continue;
				if (Files.getLastModifiedTime(entry).toInstant().isBefore(cutoff)) Files.deleteIfExists(entry);
			}
		} catch (IOException error) {
			LOGGER.debug("Could not prune the behavior class cache: {}", error.toString());
		}
	}

	/**
	 * Everything cached class files were compiled against: every loaded mod and version (the game, Fabric API and
	 * this mod among them), this mod's own JAR, and the Java release. A change to any of them compiles afresh.
	 */
	public static String environment(net.fabricmc.loader.api.FabricLoader loader) {
		java.util.List<String> lines = new java.util.ArrayList<>();
		for (net.fabricmc.loader.api.ModContainer mod : loader.getAllMods()) {
			lines.add(mod.getMetadata().getId() + "@" + mod.getMetadata().getVersion().getFriendlyString());
		}
		java.util.Collections.sort(lines);
		loader.getModContainer(com.yeyito.littlechemistry.LittleChemistry.MOD_ID).ifPresent(own -> {
			for (java.nio.file.Path origin : own.getOrigin().getPaths()) {
				try {
					lines.add("origin " + origin.getFileName() + " " + java.nio.file.Files.size(origin) + " "
							+ java.nio.file.Files.getLastModifiedTime(origin).toMillis());
				} catch (java.io.IOException | RuntimeException unknown) {
					lines.add("origin " + origin);
				}
			}
		});
		lines.add("java " + Runtime.version().feature());
		return String.join("\n", lines);
	}

	/**
	 * The cache a server (dedicated or integrated) loads world behaviors from, so a restart does not recompile hundreds
	 * of behaviors on the server thread (486 took 34 s in Dec 2026). Verification of new or repaired source never reads
	 * it; only unchanged, already-published source is loaded from here.
	 */
	public static CompiledBehaviorCache forServer() {
		CompiledBehaviorCache cache = serverCache;
		if (cache != null) return cache;
		synchronized (CompiledBehaviorCache.class) {
			if (serverCache == null) {
				net.fabricmc.loader.api.FabricLoader loader = net.fabricmc.loader.api.FabricLoader.getInstance();
				// A development run loads the mod from class directories whose size and time do not change with
				// every rebuild, so cached classes could link against an older API; compile fresh there.
				boolean fromJar = loader.getModContainer(com.yeyito.littlechemistry.LittleChemistry.MOD_ID)
						.map(own -> own.getOrigin().getPaths().stream().allMatch(java.nio.file.Files::isRegularFile))
						.orElse(false);
				if (!fromJar) return null;
				serverCache = new CompiledBehaviorCache(loader.getGameDir().resolve(".little-chemistry")
						.resolve("server-behaviors").toAbsolutePath().normalize(), environment(loader));
				serverCache.prune(java.time.Duration.ofDays(30));
			}
			return serverCache;
		}
	}

	/** Stores published classes for the next start without blocking the caller. */
	public static void storeForServer(String source, Map<String, byte[]> classFiles) {
		CompiledBehaviorCache cache = forServer();
		if (cache == null || classFiles == null || classFiles.isEmpty()) return;
		Thread.ofVirtual().name("Little Chemistry behavior cache").start(() -> cache.store(source, classFiles));
	}

	private static volatile CompiledBehaviorCache serverCache;

	Path entry(String source) {
		return directory.resolve(key(source) + SUFFIX);
	}

	String key(String source) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			digest.update(("lc-behavior-classes/" + FORMAT + "\n" + environment + "\n").getBytes(StandardCharsets.UTF_8));
			digest.update(source.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException error) {
			throw new IllegalStateException(error);
		}
	}

	private static byte[] write(String key, Map<String, byte[]> classFiles) throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream output = new DataOutputStream(bytes)) {
			output.writeInt(MAGIC);
			output.writeInt(FORMAT);
			output.writeUTF(key);
			output.writeInt(classFiles.size());
			for (Map.Entry<String, byte[]> classFile : classFiles.entrySet()) {
				output.writeUTF(classFile.getKey());
				output.writeInt(classFile.getValue().length);
				output.write(classFile.getValue());
			}
		}
		return bytes.toByteArray();
	}

	private static Map<String, byte[]> read(byte[] bytes, String key) throws IOException {
		try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(bytes))) {
			if (input.readInt() != MAGIC || input.readInt() != FORMAT || !key.equals(input.readUTF())) {
				throw new IOException("not an entry for this source and environment");
			}
			int count = input.readInt();
			if (count <= 0 || count > 10_000) throw new IOException("bad class count " + count);
			Map<String, byte[]> classFiles = new LinkedHashMap<>();
			for (int index = 0; index < count; index++) {
				String name = input.readUTF();
				int length = input.readInt();
				if (length <= 0 || length > bytes.length) throw new IOException("bad class length " + length);
				byte[] classFile = new byte[length];
				input.readFully(classFile);
				classFiles.put(name, classFile);
			}
			if (input.read() != -1) throw new IOException("trailing bytes");
			return classFiles;
		}
	}

	private static void touch(Path entry) {
		try {
			Files.setLastModifiedTime(entry, FileTime.from(Instant.now()));
		} catch (IOException ignored) {
			// Only affects pruning.
		}
	}
}
