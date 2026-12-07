package com.yeyito.littlechemistry.behavior;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;

/**
 * Private copies of the mod JARs this game started with, so runtime compilation always sees the exact code that is
 * running. Without them, replacing or deleting a JAR in {@code mods/} while the game runs (an update dropped in
 * mid-session) removes the mod's own classes from the compiler and every generated behavior fails to compile.
 */
public final class CompileJarSnapshots {
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/compiler");
	private static final Map<Path, Path> SNAPSHOTS = new LinkedHashMap<>();
	private static final Map<String, Path> NESTED = new LinkedHashMap<>();
	private static Path own;

	private CompileJarSnapshots() {
	}

	/** Copies every mod JAR loaded from the game's mods folder; called once at mod initialization. */
	public static synchronized void capture() {
		if (!SNAPSHOTS.isEmpty()) return;
		FabricLoader loader = FabricLoader.getInstance();
		Path root = RuntimeStorage.gameCacheDir().resolve("compile-jars").toAbsolutePath().normalize();
		Path mods = loader.getGameDir().resolve("mods").toAbsolutePath().normalize();
		try {
			removeStale(root);
			own = root.resolve(Long.toString(ProcessHandle.current().pid()));
			Files.createDirectories(own);
			int index = 0;
			for (var mod : loader.getAllMods()) {
				if (mod.getOrigin().getKind() != net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH) continue;
				for (Path origin : mod.getOrigin().getPaths()) {
					Path source = normalized(origin);
					if (source == null || !source.startsWith(mods) || !Files.isRegularFile(source)
							|| SNAPSHOTS.containsKey(source)) continue;
					Path copy = own.resolve((index++) + "-" + source.getFileName());
					Files.copy(source, copy, StandardCopyOption.REPLACE_EXISTING);
					SNAPSHOTS.put(source, copy);
				}
			}
		} catch (IOException | RuntimeException error) {
			LOGGER.warn("Could not snapshot mod JARs for runtime compilation; replacing a mod JAR while the game runs "
					+ "may break generated behaviors until restart: {}", error.toString());
		}
	}

	/** The running code's copy of a mod-folder JAR, or the path itself when there is none. */
	static synchronized Path forCompile(Path path) {
		Path source = normalized(path);
		if (source == null) return path;
		return SNAPSHOTS.getOrDefault(source, path);
	}

	/**
	 * A JAR holding the classes of a nested (jar-in-jar) mod such as each Fabric API module. Those mods have no file
	 * of their own, so the compiler could not see them: generated code that used Fabric's transfer API or conventional
	 * tags failed to compile although INDEX.txt listed the classes. A JAR, not a directory: ECJ lists class directories
	 * afresh on every package lookup, which made each world-load compile take seconds.
	 */
	static synchronized Path nested(net.fabricmc.loader.api.ModContainer mod) {
		String key = mod.getMetadata().getId() + "-" + mod.getMetadata().getVersion().getFriendlyString();
		Path existing = NESTED.get(key);
		if (existing != null) return existing;
		if (own == null) return null;
		Path destination = own.resolve("nested").resolve(key.replaceAll("[^A-Za-z0-9._+-]", "_") + ".jar");
		try {
			Files.createDirectories(destination.getParent());
			Set<String> written = new HashSet<>();
			try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(destination))) {
				for (Path root : mod.getRootPaths()) {
					try (Stream<Path> files = Files.walk(root)) {
						for (Path file : files.filter(Files::isRegularFile).toList()) {
							String relative = root.relativize(file).toString().replace('\\', '/');
							if (!relative.endsWith(".class") || !written.add(relative)) continue;
							jar.putNextEntry(new JarEntry(relative));
							Files.copy(file, jar);
							jar.closeEntry();
						}
					}
				}
			}
			NESTED.put(key, destination);
			return destination;
		} catch (IOException | RuntimeException error) {
			LOGGER.warn("Could not expose nested mod {} to runtime compilation: {}", key, error.toString());
			return null;
		}
	}

	private static Path normalized(Path path) {
		try {
			if (!path.getFileSystem().equals(Path.of(".").getFileSystem())) return null;
			return path.toAbsolutePath().normalize();
		} catch (RuntimeException error) {
			return null;
		}
	}

	/** Deletes the snapshot folders of game processes that are no longer running. */
	private static void removeStale(Path root) throws IOException {
		if (!Files.isDirectory(root)) return;
		try (Stream<Path> children = Files.list(root)) {
			for (Path child : children.toList()) {
				long pid;
				try {
					pid = Long.parseLong(child.getFileName().toString());
				} catch (NumberFormatException notOurs) {
					continue;
				}
				if (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)) continue;
				try (Stream<Path> files = Files.walk(child)) {
					for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
				} catch (IOException ignored) {
					// A locked leftover is harmless; the next start tries again.
				}
			}
		}
	}
}
