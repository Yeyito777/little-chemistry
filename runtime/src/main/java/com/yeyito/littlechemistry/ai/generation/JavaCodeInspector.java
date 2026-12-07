package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.behavior.DynamicBehavior;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/** Backs the workspace's virtual, lazily decompiled runtime class source tree. */
final class JavaCodeInspector {
	private static final Logger LOGGER = LoggerFactory.getLogger(JavaCodeInspector.class);
	private static volatile List<ClassEntry> classIndex;

	private JavaCodeInspector() {
	}

	static void writeIndex(Path destination) throws IOException {
		StringBuilder index = new StringBuilder();
		for (ClassEntry entry : classes()) {
			index.append(entry.modId()).append('\t').append(entry.className()).append('\n');
		}
		Files.createDirectories(destination.getParent());
		Path temporary = destination.resolveSibling(destination.getFileName() + ".tmp");
		Files.writeString(temporary, index, StandardCharsets.UTF_8);
		Files.move(temporary, destination, StandardCopyOption.REPLACE_EXISTING);
	}

	static String decompile(String className) throws IOException {
		try {
			Class<?> type = Class.forName(className, false, DynamicBehavior.class.getClassLoader());
			return JavaSourceDecompiler.decompile(type).javaSource();
		} catch (ClassNotFoundException | LinkageError | IllegalStateException notLoadable) {
			// Client classes on a dedicated server, mixins, and classes whose dependencies are absent cannot be
			// loaded here, but their bytecode is on the compile class path.
			Path root = classPathRoot(className);
			if (root != null) return JavaSourceDecompiler.decompile(className, root).javaSource();
			throw new IOException(missingClassMessage(className));
		} catch (Error mixinOrLoadFailure) {
			if (mixinOrLoadFailure instanceof VirtualMachineError fatal) throw fatal;
			Path root = classPathRoot(className);
			if (root != null) return JavaSourceDecompiler.decompile(className, root).javaSource();
			throw new IOException("Class " + className + " could not be loaded: " + safeMessage(mixinOrLoadFailure));
		}
	}

	/** Explains a missing class with the nearest indexed names, so the next call can be right. */
	static String missingClassMessage(String className) {
		String simple = className.substring(className.lastIndexOf('.') + 1).replaceAll("\\$.*", "");
		List<String> simpleNames = classes().stream().map(entry -> simpleName(entry.className())).distinct().toList();
		List<String> close = CompileHints.closest(simpleNames, simple);
		List<String> suggestions = new ArrayList<>();
		for (String name : close) {
			suggestions.addAll(qualifiedNamesFor(name).stream().limit(2).toList());
			if (suggestions.size() >= 6) break;
		}
		return "No class " + className + " exists in Minecraft 26.3 or on the compile class path"
				+ (suggestions.isEmpty() ? "" : "; closest: " + String.join(", ", suggestions))
				+ ". Search reference/classes/INDEX.txt.";
	}

	/** Fully qualified indexed names whose simple name is {@code simpleName} (nested classes use $). */
	static List<String> qualifiedNamesFor(String simpleName) {
		List<String> names = new ArrayList<>();
		for (ClassEntry entry : classes()) {
			if (simpleName(entry.className()).equals(simpleName)) names.add(entry.className());
		}
		return names;
	}

	private static String simpleName(String className) {
		return className.substring(className.lastIndexOf('.') + 1);
	}

	private static Path classPathRoot(String className) {
		String resource = className.replace('.', '/') + ".class";
		for (Path root : DynamicBehaviorCompiler.compileClassPath().keySet()) {
			if (Files.isDirectory(root)) {
				if (Files.isRegularFile(root.resolve(resource))) return root;
			} else {
				try (JarFile jar = new JarFile(root.toFile())) {
					if (jar.getJarEntry(resource) != null) return root;
				} catch (IOException ignored) {
					// An unreadable entry cannot supply the class.
				}
			}
		}
		return null;
	}

	/** Every class on the exact compile class path, labelled by mod id, "library", or "client". */
	private static List<ClassEntry> classes() {
		List<ClassEntry> cached = classIndex;
		if (cached != null) return cached;
		synchronized (JavaCodeInspector.class) {
			if (classIndex != null) return classIndex;
			long started = System.nanoTime();
			List<ClassEntry> entries = new ArrayList<>();
			Set<String> seen = new HashSet<>();
			for (var entry : DynamicBehaviorCompiler.compileClassPath().entrySet()) {
				Path root = entry.getKey();
				if (Files.isDirectory(root)) indexRoot(entries, seen, entry.getValue(), root);
				else indexJar(entries, seen, entry.getValue(), root);
			}
			entries.sort(Comparator.comparing(ClassEntry::className));
			classIndex = List.copyOf(entries);
			LOGGER.info("Indexed {} Java classes for the generation source mirror in {} ms",
					classIndex.size(), (System.nanoTime() - started) / 1_000_000L);
			return classIndex;
		}
	}

	private static boolean indexed(String className) {
		// Synthetic lambda/anonymous classes are noise for a model choosing an API.
		return !className.isBlank() && !className.matches(".*\\$\\d+.*") && !className.endsWith("package-info");
	}

	private static void indexRoot(List<ClassEntry> destination, Set<String> seen, String modId, Path root) {
		try (Stream<Path> paths = Files.walk(root)) {
			paths.filter(Files::isRegularFile)
					.map(root::relativize)
					.map(Path::toString)
					.filter(path -> path.endsWith(".class") && !path.endsWith("module-info.class"))
					.map(path -> path.substring(0, path.length() - 6).replace('/', '.').replace('\\', '.'))
					.filter(JavaCodeInspector::indexed)
					.forEach(name -> {
						if (seen.add(name)) destination.add(new ClassEntry(modId, name));
					});
		} catch (IOException | RuntimeException error) {
			LOGGER.debug("Could not index Java classes under {}", root, error);
		}
	}

	private static void indexJar(List<ClassEntry> destination, Set<String> seen, String modId, Path jarPath) {
		try (JarFile jar = new JarFile(jarPath.toFile())) {
			jar.stream().map(java.util.jar.JarEntry::getName)
					.filter(name -> name.endsWith(".class") && !name.endsWith("module-info.class")
							&& !name.startsWith("META-INF/"))
					.map(name -> name.substring(0, name.length() - 6).replace('/', '.'))
					.filter(JavaCodeInspector::indexed)
					.forEach(name -> {
						if (seen.add(name)) destination.add(new ClassEntry(modId, name));
					});
		} catch (IOException | RuntimeException error) {
			LOGGER.debug("Could not index Java classes in {}", jarPath, error);
		}
	}

	private static String safeMessage(Throwable error) {
		String message = error.getMessage();
		if (message == null || message.isBlank()) return error.getClass().getSimpleName();
		String safe = message.replaceAll("[\\r\\n]+", " ").trim();
		return safe.length() <= 2_000 ? safe : safe.substring(0, 2_000) + "…";
	}

	private record ClassEntry(String modId, String className) {
	}
}
