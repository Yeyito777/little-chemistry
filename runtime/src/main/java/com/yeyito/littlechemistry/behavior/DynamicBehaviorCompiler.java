package com.yeyito.littlechemistry.behavior;

import net.fabricmc.loader.api.FabricLoader;
import org.eclipse.jdt.internal.compiler.tool.EclipseCompiler;

import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.StringWriter;
import java.lang.reflect.Constructor;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;

public final class DynamicBehaviorCompiler {
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("little_chemistry/compiler");
	public static final String GENERATED_CLASS_NAME = "GeneratedBehaviorImpl";
	/**
	 * Behavior source limit. 64k cut whole features from vehicles that carry their own physics (Dec 2026 audit); the
	 * catalog payload, not this cap, bounds total size.
	 */
	public static final int MAX_SOURCE_CHARS = 262_144;
	private static final java.util.regex.Pattern PACKAGE_DECLARATION = java.util.regex.Pattern.compile(
			"(?m)^\\s*package\\s+[A-Za-z_$][A-Za-z0-9_$.]*\\s*;");

	private DynamicBehaviorCompiler() {
	}

	public static Compiled compile(String source) {
		String normalized = normalize(source);
		EclipseCompiler compiler = new EclipseCompiler();
		try (RuntimeCompilerSupport.CompilationPermit ignored = RuntimeCompilerSupport.acquireCompilationPermit();
				PooledFiles pooled = PooledFiles.acquire(compiler)) {
			List<SourceFile> units = new ArrayList<>();
			units.add(new SourceFile(GENERATED_CLASS_NAME + ".java", DynamicBehaviorSource.behaviorPart(normalized)));
			for (DynamicBehaviorSource.HelperUnit helper : DynamicBehaviorSource.helperUnits(normalized)) {
				units.add(new SourceFile(helper.path(), helper.source()));
			}
			Pass plain = pass(compiler, pooled.files, units, PrivateAccess.Level.NONE);
			if (plain.classFiles != null) return define(normalized, plain.classFiles);
			// Only private/protected members stood in the way: compile against a widened view and bind those
			// accesses at run time (PrivateAccess). A pass that adds errors of its own (a protected override now
			// "reduces visibility") falls back to the narrower view, then to the plain errors.
			if (PrivateAccess.visibilityFailure(plain.diagnostics)) {
				Set<String> plainErrors = PrivateAccess.errorKeys(plain.diagnostics);
				for (PrivateAccess.Level level : List.of(PrivateAccess.Level.ALL, PrivateAccess.Level.PRIVATE)) {
					Pass widened = pass(compiler, pooled.files, units, level);
					if (widened.classFiles != null) {
						return define(normalized, PrivateAccess.rewrite(widened.classFiles,
								DynamicBehavior.class.getClassLoader()));
					}
					if (plainErrors.containsAll(PrivateAccess.errorKeys(widened.diagnostics))) {
						throw new IllegalArgumentException(compilationFailure(widened.diagnostics, widened.output));
					}
				}
			}
			throw new IllegalArgumentException(compilationFailure(plain.diagnostics, plain.output));
		} catch (IOException error) {
			throw new IllegalArgumentException("Java compiler I/O failed: " + safeMessage(error), error);
		}
	}

	private record Pass(Map<String, byte[]> classFiles, List<Diagnostic<? extends JavaFileObject>> diagnostics,
			StringWriter output) {
	}

	private static Pass pass(EclipseCompiler compiler, StandardJavaFileManager standardFiles, List<SourceFile> units,
			PrivateAccess.Level access) {
		DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
		StringWriter compilerOutput = new StringWriter();
		MemoryFileManager files = new MemoryFileManager(standardFiles, units, access);
		List<String> options = List.of(
				"--release", "25",
				"-proc:none",
				"-encoding", StandardCharsets.UTF_8.name(),
				"-g:source,lines"
		);
		boolean succeeded = Boolean.TRUE.equals(compiler.getTask(
				compilerOutput,
				files,
				diagnostics,
				options,
				null,
				units
		).call());
		return new Pass(succeeded ? files.classFiles() : null, diagnostics.getDiagnostics(), compilerOutput);
	}

	/**
	 * Loads class files an earlier {@link #compile} emitted for {@code source} (see {@link Compiled#classFiles()}),
	 * with the same checks, without running the compiler. Callers must only pass bytes compiled against the classes
	 * now loaded; anything that does not link throws like a failed compile.
	 */
	public static Compiled load(String source, Map<String, byte[]> classFiles) {
		return define(normalize(source), Map.copyOf(classFiles));
	}

	private static Compiled define(String normalized, Map<String, byte[]> classFiles) {
		if (!classFiles.containsKey(GENERATED_CLASS_NAME)) {
			throw new IllegalArgumentException("Generated behavior did not emit " + GENERATED_CLASS_NAME);
		}
		try {
			GeneratedClassLoader classLoader = new GeneratedClassLoader(
					DynamicBehavior.class.getClassLoader(), classFiles);
			classLoader.linkAll();
			Class<?> generated = Class.forName(GENERATED_CLASS_NAME, false, classLoader);
			if (!DynamicBehavior.class.isAssignableFrom(generated)) {
				throw new IllegalArgumentException(GENERATED_CLASS_NAME + " must implement DynamicBehavior");
			}
			validateCapabilities(normalized, generated, classFiles.get(GENERATED_CLASS_NAME));
			@SuppressWarnings("unchecked")
			Class<? extends DynamicBehavior> behaviorClass = (Class<? extends DynamicBehavior>) generated;
			Constructor<? extends DynamicBehavior> constructor = behaviorClass.getConstructor();
			return new Compiled(normalized, constructor, classLoader, classFiles);
		} catch (ReflectiveOperationException | LinkageError error) {
			String missing = clientOnlyMissing(error);
			if (missing != null) {
				throw new IllegalArgumentException("Generated behavior class is invalid: " + missing + " is client-only, "
						+ "and a dedicated server must load it to verify " + GENERATED_CLASS_NAME + "'s own code (for example "
						+ "where a client type is assigned to or passed as a shared type such as Player or Entity). Move "
						+ "code that uses client types into a nested class (e.g. `static final class Client { static void "
						+ "register(Live live) {...} }`) and call it only under `if (live.isClient())`; that nested class, "
						+ "its signatures, and lambdas there may use client types freely.", error);
			}
			throw new IllegalArgumentException("Generated behavior class is invalid: " + safeMessage(error), error);
		}
	}

	/**
	 * The binary name of a client-only class this game cannot load (a dedicated server has none), or null when
	 * {@code error} is anything else. Every generated source compiled against the client classes too, so on a server
	 * such a failure only means code that runs on clients.
	 */
	static String clientOnlyMissing(Throwable error) {
		for (Throwable cause = error; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
			if (!(cause instanceof NoClassDefFoundError) && !(cause instanceof ClassNotFoundException)) continue;
			String message = cause.getMessage();
			if (message == null) continue;
			Matcher environment = KNOT_ENVIRONMENT.matcher(message);
			String name = (environment.find() ? environment.group(1) : message.strip()).replace('/', '.');
			if (name.startsWith("net.minecraft.client.") || name.startsWith("com.mojang.blaze3d.")
					|| name.startsWith("com.yeyito.littlechemistry.client.")) {
				return name;
			}
		}
		return null;
	}

	private static final java.util.regex.Pattern KNOT_ENVIRONMENT =
			java.util.regex.Pattern.compile("Cannot load class (\\S+) in environment type");

	/**
	 * A configured file manager reused across behavior compiles. A fresh one per compile reopened every class path
	 * JAR and re-read its package listings, which dominated world-load compile time; ECJ only flushes it between tasks.
	 * At most one per compilation permit exists; a changed class path (the client JAR appearing) retires old ones.
	 */
	private static final class PooledFiles implements AutoCloseable {
		private static final java.util.Deque<PooledFiles> IDLE = new java.util.ArrayDeque<>();
		private final Set<Path> classPath;
		private final StandardJavaFileManager files;

		private PooledFiles(Set<Path> classPath, StandardJavaFileManager files) {
			this.classPath = classPath;
			this.files = files;
		}

		static PooledFiles acquire(EclipseCompiler compiler) throws IOException {
			Set<Path> classPath = compileClassPath().keySet();
			PooledFiles idle;
			synchronized (IDLE) {
				idle = IDLE.pollFirst();
			}
			if (idle != null && idle.classPath.equals(classPath)) return idle;
			if (idle != null) idle.files.close();
			StandardJavaFileManager files = compiler.getStandardFileManager(null, Locale.ROOT, StandardCharsets.UTF_8);
			files.setLocationFromPaths(StandardLocation.CLASS_PATH, classPath);
			files.setLocationFromPaths(StandardLocation.SOURCE_PATH, List.of());
			return new PooledFiles(classPath, files);
		}

		@Override
		public void close() {
			synchronized (IDLE) {
				IDLE.addFirst(this);
			}
		}
	}

	static void configureClassPath(StandardJavaFileManager files) throws IOException {
		files.setLocationFromPaths(StandardLocation.CLASS_PATH, compileClassPath().keySet());
		files.setLocationFromPaths(StandardLocation.SOURCE_PATH, List.of());
	}

	/** Libraries Minecraft's own signatures use; named by class so they resolve however the launcher loaded them. */
	private static final List<String> LIBRARY_ANCHORS = List.of(
			"it.unimi.dsi.fastutil.ints.IntList", "com.google.gson.Gson", "org.jspecify.annotations.Nullable",
			"com.google.common.collect.ImmutableList", "com.mojang.serialization.Codec", "com.mojang.datafixers.util.Pair",
			"com.mojang.brigadier.Command", "org.joml.Vector3f", "io.netty.buffer.ByteBuf", "org.slf4j.Logger",
			"org.apache.commons.lang3.StringUtils", "com.mojang.logging.LogUtils", "org.jetbrains.annotations.Nullable");
	private static volatile Map<Path, String> baseClassPath;

	/**
	 * The exact class path generated code compiles against, each entry labelled with its mod id, "library", or
	 * "client". {@code reference/classes/INDEX.txt} is built from this same list, so every indexed class compiles.
	 */
	public static Map<Path, String> compileClassPath() {
		Map<Path, String> base = baseClassPath;
		if (base == null) {
			synchronized (DynamicBehaviorCompiler.class) {
				if (baseClassPath == null) baseClassPath = buildBaseClassPath();
				base = baseClassPath;
			}
		}
		Map<Path, String> classPath = new java.util.LinkedHashMap<>(base);
		// Last, so the server's own runtime classes win for every class both JARs contain.
		Path clientClasses = ClientCompileClassPath.get();
		if (clientClasses != null) classPath.putIfAbsent(clientClasses, "client");
		return classPath;
	}

	private static Map<Path, String> buildBaseClassPath() {
		Map<Path, String> classPath = new java.util.LinkedHashMap<>();
		String configured = System.getProperty("java.class.path", "");
		if (!configured.isBlank()) {
			for (String entry : configured.split(java.io.File.pathSeparator)) {
				if (!entry.isBlank()) addClassPath(classPath, Path.of(entry), "library");
			}
		}
		boolean fabric = true;
		try {
			FabricLoader.getInstance().getAllMods().forEach(mod -> {
				String id = mod.getMetadata().getId();
				// The "java" builtin's origin is the JDK home, not a class path.
				if (id.equals("java")) return;
				var kind = mod.getOrigin().getKind();
				if (kind == net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH) {
					for (Path path : mod.getOrigin().getPaths()) addClassPath(classPath, path, id);
				} else if (kind == net.fabricmc.loader.api.metadata.ModOrigin.Kind.NESTED) {
					Path extracted = CompileJarSnapshots.nested(mod);
					if (extracted != null) classPath.putIfAbsent(extracted, id);
				}
			});
		} catch (RuntimeException | LinkageError notInGame) {
			// Fabric Loader is not initialized in ordinary unit-test JVMs; java.class.path is sufficient there.
			fabric = false;
		}
		addCodeSource(classPath, DynamicBehavior.class, "little_chemistry");
		var launcher = RuntimeCompilerSupport.fabricLauncher();
		if (launcher != null) {
			for (Path path : launcher.getClassPath()) addClassPath(classPath, path, "library");
		}
		for (String anchor : LIBRARY_ANCHORS) {
			try {
				addCodeSource(classPath, Class.forName(anchor, false, DynamicBehavior.class.getClassLoader()), "library");
			} catch (ClassNotFoundException | LinkageError absent) {
				// Not every environment ships every library.
			}
		}
		if (fabric) LOGGER.info("Runtime compile class path: {} entries", classPath.size());
		return java.util.Collections.unmodifiableMap(classPath);
	}

	private static void addCodeSource(Map<Path, String> classPath, Class<?> type, String label) {
		CodeSource source = type.getProtectionDomain().getCodeSource();
		if (source == null || source.getLocation() == null) return;
		try {
			addClassPath(classPath, Path.of(source.getLocation().toURI()), label);
		} catch (URISyntaxException | IllegalArgumentException ignored) {
			// The surrounding runtime class path remains available when a non-file code source cannot be represented.
		}
	}

	private static void addClassPath(Map<Path, String> classPath, Path path, String label) {
		try {
			Path normalized = CompileJarSnapshots.forCompile(path).toAbsolutePath().normalize();
			if (normalized.getFileSystem().equals(Path.of(".").toAbsolutePath().getFileSystem())
					&& (Files.isDirectory(normalized) || Files.isRegularFile(normalized))) {
				String existing = classPath.get(normalized);
				if (existing == null || existing.equals("library")) classPath.put(normalized, label);
			}
		} catch (RuntimeException ignored) {
			// Ignore virtual or inaccessible mod roots that the standard compiler file manager cannot consume.
		}
	}

	private static String compilationFailure(List<Diagnostic<? extends JavaFileObject>> diagnostics,
			StringWriter compilerOutput) {
		StringBuilder message = new StringBuilder("Java compilation failed");
		// Only errors when there are any: warnings sent models chasing unused-variable noise and crowded out errors.
		boolean errors = diagnostics.stream().anyMatch(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR);
		List<Diagnostic<? extends JavaFileObject>> shown = diagnostics.stream()
				.filter(diagnostic -> !errors || diagnostic.getKind() == Diagnostic.Kind.ERROR)
				.toList();
		if (shown.size() > 20) message.append(" (first 20 of ").append(shown.size()).append(")");
		shown.stream()
				.limit(20)
				.forEach(diagnostic -> {
					message.append(System.lineSeparator());
					String unit = originatingFile(diagnostic);
					if (unit.startsWith("helpers/")) message.append(unit).append(' ');
					if (diagnostic.getLineNumber() >= 0) {
						message.append("Line ").append(diagnostic.getLineNumber());
						if (diagnostic.getColumnNumber() >= 0) {
							message.append(", column ").append(diagnostic.getColumnNumber());
						}
						message.append(": ");
					}
					message.append(diagnostic.getKind().name().toLowerCase(Locale.ROOT))
							.append(": ").append(diagnostic.getMessage(Locale.ROOT));
				});
		String rawOutput = compilerOutput.toString().strip();
		if (diagnostics.isEmpty() && !rawOutput.isEmpty()) {
			message.append(System.lineSeparator()).append(rawOutput);
		}
		return message.toString();
	}

	/** ECJ gives no JavaFileObject for in-memory units, but its diagnostic keeps the unit name (helpers/x/Y.java). */
	private static String originatingFile(Diagnostic<?> diagnostic) {
		try {
			java.lang.reflect.Field field = diagnostic.getClass().getDeclaredField("val$originatingFileName");
			field.setAccessible(true);
			char[] name = (char[]) field.get(diagnostic);
			return name == null ? "" : new String(name);
		} catch (ReflectiveOperationException | RuntimeException unavailable) {
			return ""; // The line numbers are still reported.
		}
	}

	private static void validateCapabilities(String source, Class<?> generated, byte[] classFile) {
		// Read members from the class file, not reflection: reflecting resolves every signature type, and a lambda
		// taking a client type (live.client().onTick(mc -> ...)) is legal behavior that a dedicated server cannot load.
		java.lang.classfile.ClassModel model = java.lang.classfile.ClassFile.of().parse(classFile);
		Set<String> methodNames = new java.util.HashSet<>();
		model.methods().forEach(method -> methodNames.add(method.methodName().stringValue()));
		Set<DynamicBehaviorCapability> declared = DynamicBehaviorSource.capabilities(source);
		for (DynamicBehaviorCapability capability : DynamicBehaviorCapability.values()) {
			if (declared.contains(capability) && !declared.containsAll(capability.requiredCapabilities())) {
				throw new IllegalArgumentException(GENERATED_CLASS_NAME + " must declare "
						+ capability.requiredCapabilities().iterator().next().interfaceName() + " with "
						+ capability.interfaceName());
			}
			boolean implemented = capability.interfaceClass().isAssignableFrom(generated);
			if (implemented != declared.contains(capability)) {
				throw new IllegalArgumentException(GENERATED_CLASS_NAME + " must declare "
						+ capability.interfaceName() + " directly when implementing "
						+ capability.callbackName());
			}
			boolean declaresCallback = methodNames.contains(capability.callbackName());
			if (declaresCallback && !implemented) {
				throw new IllegalArgumentException(GENERATED_CLASS_NAME + " declares "
						+ capability.callbackName() + " but does not implement "
						+ capability.interfaceName());
			}
		}
		if (WorkstationBehavior.class.isAssignableFrom(generated) && hasMutableFields(model)) {
			throw new IllegalArgumentException(GENERATED_CLASS_NAME + " may only declare static final primitive or String "
					+ "constants when implementing workstation capabilities: one instance serves every placed workstation, so "
					+ "keep state in DynamicWorkstationContext");
		}
		boolean entityBehavior = EntitySpawnedBehavior.class.isAssignableFrom(generated)
				|| EntityTickBehavior.class.isAssignableFrom(generated)
				|| EntityInteractBehavior.class.isAssignableFrom(generated)
				|| EntityHurtBehavior.class.isAssignableFrom(generated)
				|| EntityAttackBehavior.class.isAssignableFrom(generated)
				|| EntityDeathBehavior.class.isAssignableFrom(generated)
				|| EntityGoalsBehavior.class.isAssignableFrom(generated)
				|| CreatureEventBehavior.class.isAssignableFrom(generated)
				|| VehicleBehavior.class.isAssignableFrom(generated);
		if (entityBehavior && hasMutableFields(model)) {
			throw new IllegalArgumentException(GENERATED_CLASS_NAME + " may only declare static final primitive or String "
					+ "constants when implementing entity capabilities: one instance serves every entity, so keep state in "
					+ "DynamicEntityState");
		}
	}

	/**
	 * Primitive and String constants are shared safely; any other field (including a static final map) would be state
	 * shared by every block or entity of this kind.
	 */
	private static boolean hasMutableFields(java.lang.classfile.ClassModel generated) {
		return generated.fields().stream().anyMatch(field -> {
			java.lang.classfile.AccessFlags flags = field.flags();
			if (flags.has(java.lang.reflect.AccessFlag.SYNTHETIC)) return false;
			String descriptor = field.fieldType().stringValue();
			boolean constantType = descriptor.length() == 1 || descriptor.equals("Ljava/lang/String;");
			return !(flags.has(java.lang.reflect.AccessFlag.STATIC) && flags.has(java.lang.reflect.AccessFlag.FINAL)
					&& constantType);
		});
	}

	private static String normalize(String source) {
		if (source == null || source.isBlank()) {
			throw new IllegalArgumentException("Behavior source is empty");
		}
		String normalized = source.strip();
		if (normalized.indexOf('\0') >= 0) throw new IllegalArgumentException("Behavior source must be valid text");
		if (normalized.length() > MAX_SOURCE_CHARS) {
			throw new IllegalArgumentException("Behavior source is " + normalized.length() + " characters; the limit is "
					+ MAX_SOURCE_CHARS);
		}
		Matcher declaredPackage = PACKAGE_DECLARATION.matcher(DynamicBehaviorSource.behaviorPart(normalized));
		if (declaredPackage.find()) {
			throw new IllegalArgumentException(GENERATED_CLASS_NAME + " must be in the default package: remove `"
					+ declaredPackage.group().strip() + "`");
		}
		return normalized;
	}

	private static String safeMessage(Throwable error) {
		String message = error.getMessage();
		if (message == null || message.isBlank()) return error.getClass().getSimpleName();
		String oneLine = message.replaceAll("[\\r\\n]+", " ").trim();
		return oneLine.length() <= 2_000 ? oneLine : oneLine.substring(0, 2_000) + "…";
	}

	/** {@code classFiles} are the emitted class files by binary name, enough to {@link #load} the behavior again. */
	public record Compiled(
			String source,
			Constructor<? extends DynamicBehavior> constructor,
			ClassLoader classLoader,
			Map<String, byte[]> classFiles
	) {
		public DynamicBehavior instantiate() {
			try {
				return constructor.newInstance();
			} catch (ReflectiveOperationException | LinkageError error) {
				throw new IllegalArgumentException("Could not instantiate generated behavior: " + safeMessage(error), error);
			}
		}
	}

	private static final class SourceFile extends SimpleJavaFileObject {
		private final String path;
		private final String source;

		private SourceFile(String path, String source) {
			super(URI.create("string:///" + path), Kind.SOURCE);
			this.path = path;
			this.source = source;
		}

		@Override
		public CharSequence getCharContent(boolean ignoreEncodingErrors) {
			return source;
		}

		@Override
		public String getName() {
			return path;
		}
	}

	private static final class ClassFile extends SimpleJavaFileObject {
		private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

		private ClassFile(String className) {
			super(URI.create("memory:///" + className.replace('.', '/') + Kind.CLASS.extension), Kind.CLASS);
		}

		@Override
		public OutputStream openOutputStream() {
			return bytes;
		}

		private byte[] bytes() {
			return bytes.toByteArray();
		}
	}

	private static final class MemoryFileManager extends RuntimeClassPathFileManager {
		private final List<SourceFile> sources;
		private final Map<String, ClassFile> outputs = new TreeMap<>();

		private MemoryFileManager(StandardJavaFileManager fileManager, List<SourceFile> sources,
				PrivateAccess.Level access) {
			super(fileManager, access);
			this.sources = sources;
		}

		@Override
		public boolean hasLocation(Location location) {
			return location == StandardLocation.SOURCE_PATH || super.hasLocation(location);
		}

		@Override
		public boolean contains(Location location, FileObject file) throws IOException {
			if (location == StandardLocation.SOURCE_PATH && sources.contains(file)) return true;
			return super.contains(location, file);
		}

		@Override
		public JavaFileObject getJavaFileForOutput(Location location, String className,
				JavaFileObject.Kind kind, FileObject sibling) {
			if (kind != JavaFileObject.Kind.CLASS) {
				throw new IllegalArgumentException("Unexpected compiler output kind: " + kind);
			}
			// ECJ names packaged outputs with slashes (helpers/x/Name); class loading needs binary names.
			String binaryName = className.replace('/', '.');
			ClassFile output = new ClassFile(binaryName);
			outputs.put(binaryName, output);
			return output;
		}

		private Map<String, byte[]> classFiles() {
			Map<String, byte[]> result = new TreeMap<>();
			outputs.forEach((name, output) -> result.put(name, output.bytes()));
			return Map.copyOf(result);
		}
	}

	private static final class GeneratedClassLoader extends ClassLoader {
		private final Map<String, byte[]> classFiles;

		private GeneratedClassLoader(ClassLoader parent, Map<String, byte[]> classFiles) {
			super(parent);
			this.classFiles = classFiles;
		}

		@Override
		protected Class<?> findClass(String name) throws ClassNotFoundException {
			byte[] bytes = classFiles.get(name);
			if (bytes == null) return super.findClass(name);
			return defineClass(name, bytes, 0, bytes.length);
		}

		@Override
		protected synchronized Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
			if (!classFiles.containsKey(name)) return super.loadClass(name, resolve);
			Class<?> loaded = findLoadedClass(name);
			if (loaded == null) loaded = findClass(name);
			if (resolve) resolveClass(loaded);
			return loaded;
		}

		private void linkAll() throws ClassNotFoundException {
			List<Class<?>> generated = new ArrayList<>();
			for (String name : classFiles.keySet()) {
				Class<?> type = loadClass(name, false);
				resolveClass(type);
				generated.add(type);
			}
			// Reflection links (verifies) each class and resolves its member signatures without running generated
			// static initializers. A dedicated server has no client classes: a client-typed signature, or a nested
			// class that only clients load, is legal there; only the behavior class's own verification must pass.
			for (Class<?> type : generated) {
				try {
					type.getDeclaredConstructors();
				} catch (LinkageError error) {
					if (type.getName().equals(GENERATED_CLASS_NAME) || clientOnlyMissing(error) == null) throw error;
					continue;
				}
				try {
					type.getDeclaredMethods();
					type.getDeclaredFields();
				} catch (LinkageError error) {
					if (clientOnlyMissing(error) == null) throw error;
				}
				type.getDeclaredClasses();
			}
		}
	}
}
