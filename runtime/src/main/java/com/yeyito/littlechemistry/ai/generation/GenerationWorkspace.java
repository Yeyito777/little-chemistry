package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCompiler;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import com.yeyito.littlechemistry.content.DynamicContentType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A real, isolated coding workspace backed by one world's persistent generated-mod source tree. */
public final class GenerationWorkspace implements AutoCloseable {
	static final Set<String> SOURCE_DIRECTORIES = Set.of(
			"blocks", "armors", "items", "entities", "particles", "textures", "sounds", "workstations", "helpers");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final int MAX_PUBLISHED_FILES = 2_000;
	private static final long MAX_PUBLISHED_BYTES = 16L * 1024L * 1024L;
	private static final Set<Path> PREPARED_REFERENCE_ROOTS = new java.util.HashSet<>();
	private static final java.util.IdentityHashMap<com.yeyito.littlechemistry.content.GeneratedContentSpec, PendingSource>
			PENDING_SOURCES = new java.util.IdentityHashMap<>();
	private static final java.util.Map<Path, Set<String>> RESERVED_IDENTIFIERS = new java.util.HashMap<>();

	private final Path worldRoot;
	private final Path jobRoot;
	private final Path referenceRoot;
	private final String jobId;
	/** The shared read-only snapshot behind {@code existing/}; null for test workspaces, which have their own. */
	private final ExistingSnapshot.Lease existing;
	private DynamicBehaviorCompiler.Compiled cachedBehavior;
	private boolean staged;
	/** Set when the job is suspended for a restart: closing then keeps the directory for the next server process. */
	private volatile boolean kept;

	private GenerationWorkspace(Path worldRoot, Path jobRoot, Path referenceRoot, String jobId,
			ExistingSnapshot.Lease existing) {
		this.worldRoot = worldRoot;
		this.jobRoot = jobRoot;
		this.referenceRoot = referenceRoot;
		this.jobId = jobId;
		this.existing = existing;
	}

	static GenerationWorkspace testing(Path requestedWorldRoot, Path requestedJobRoot) throws IOException {
		Path worldRoot = requestedWorldRoot.toAbsolutePath().normalize();
		Path jobRoot = requestedJobRoot.toAbsolutePath().normalize();
		Files.createDirectories(worldRoot);
		Files.createDirectories(jobRoot);
		for (String directory : SOURCE_DIRECTORIES) {
			Files.createDirectories(worldRoot.resolve(directory));
			Files.createDirectories(jobRoot.resolve(directory));
		}
		return new GenerationWorkspace(worldRoot, jobRoot, worldRoot.resolve("reference"),
				"test-" + UUID.randomUUID(), null);
	}

	static GenerationWorkspace open(Path requestedWorldRoot, GenerationRequest request) throws IOException {
		Path worldRoot = requestedWorldRoot.toAbsolutePath().normalize();
		Files.createDirectories(worldRoot);
		for (String directory : SOURCE_DIRECTORIES) Files.createDirectories(worldRoot.resolve(directory));
		Path referenceRoot = worldRoot.resolve("reference");
		prepareReference(referenceRoot);

		String jobId = UUID.randomUUID().toString();
		Path jobRoot = worldRoot.resolve(".jobs").resolve(jobId);
		ExistingSnapshot.Lease existing = ExistingSnapshot.acquire(worldRoot);
		try {
			Files.createDirectories(jobRoot);
			Files.createDirectories(jobRoot.resolve(".littlechemistry"));
			for (String directory : SOURCE_DIRECTORIES) Files.createDirectories(jobRoot.resolve(directory));
			linkExisting(jobRoot, existing);
			copyReferenceIndexes(referenceRoot, jobRoot.resolve("reference"), request.runtimeHost());
			if (request.flexible()) ItemIndex.write(jobRoot);
			writeText(jobRoot.resolve("request.json"), GSON.toJson(encodeRequest(request)));
			if (!request.flexible()) writeFixedSkeleton(jobRoot, request);
			return new GenerationWorkspace(worldRoot, jobRoot, referenceRoot, jobId, existing);
		} catch (IOException | RuntimeException failure) {
			existing.close();
			deleteTree(jobRoot);
			throw failure;
		}
	}

	/**
	 * The workspace of a job journaled by an earlier server process ({@link GenerationJob}), exactly as its
	 * conversation left it, with {@code existing/} linked again to the world's current snapshot (the previous one was
	 * reset at start). Null when the directory is gone or is not a job directory of this world; the job then starts
	 * over.
	 */
	static GenerationWorkspace reopen(Path requestedWorldRoot, Path requestedJobRoot) throws IOException {
		Path worldRoot = requestedWorldRoot.toAbsolutePath().normalize();
		Path jobRoot = requestedJobRoot.toAbsolutePath().normalize();
		if (!jobRoot.getParent().equals(worldRoot.resolve(".jobs"))
				|| !Files.isDirectory(jobRoot.resolve(".littlechemistry"), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
			return null;
		}
		Path referenceRoot = worldRoot.resolve("reference");
		prepareReference(referenceRoot);
		ExistingSnapshot.Lease existing = ExistingSnapshot.acquire(worldRoot);
		try {
			for (String name : List.of("existing", ".existing-sourcepath")) {
				Path link = jobRoot.resolve(name);
				// Its snapshot was reset at start, so the link dangles (and Files.exists, which follows it, says no).
				if (Files.isSymbolicLink(link)) Files.delete(link);
				else deleteTree(link);
			}
			linkExisting(jobRoot, existing);
			for (String directory : SOURCE_DIRECTORIES) Files.createDirectories(jobRoot.resolve(directory));
			return new GenerationWorkspace(worldRoot, jobRoot, referenceRoot, jobRoot.getFileName().toString(), existing);
		} catch (IOException | RuntimeException failure) {
			existing.close();
			throw failure;
		}
	}

	/** Keeps this job's directory when it closes: the job was suspended and continues after a restart. */
	void keep() {
		kept = true;
	}

	/**
	 * {@code existing/} and {@code .existing-sourcepath} in a job are links to the world's shared read-only snapshot:
	 * the model reads them like directories, and the app sandbox (which resolves links) keeps them read-only.
	 */
	private static void linkExisting(Path jobRoot, ExistingSnapshot.Lease existing) throws IOException {
		try {
			Files.createSymbolicLink(jobRoot.resolve("existing"), existing.existing());
			Files.createSymbolicLink(jobRoot.resolve(".existing-sourcepath"), existing.sourcePath());
		} catch (IOException | UnsupportedOperationException noLinks) {
			// A file system without symbolic links (Windows without the privilege): copy, as jobs did before.
			Files.deleteIfExists(jobRoot.resolve("existing"));
			Files.deleteIfExists(jobRoot.resolve(".existing-sourcepath"));
			copyTree(existing.existing(), jobRoot.resolve("existing"), 200_000, 2L << 30);
			copyTree(existing.sourcePath(), jobRoot.resolve(".existing-sourcepath"), 200_000, 2L << 30);
		}
	}

	/**
	 * A repair workspace for one published content: its complete published source under {@code <category>/<name>/}
	 * (plus its textures/particles/helpers), the world's other content under {@code existing/}, and the reference tree.
	 * {@code jobRoot} may be the original job's path so the original conversation's working directory exists again.
	 */
	static GenerationWorkspace openRepair(Path requestedWorldRoot, Path requestedJobRoot, DynamicContentDefinition definition)
			throws IOException {
		Path worldRoot = requestedWorldRoot.toAbsolutePath().normalize();
		Path jobRoot = requestedJobRoot.toAbsolutePath().normalize();
		Path referenceRoot = worldRoot.resolve("reference");
		prepareReference(referenceRoot);
		if (Files.exists(jobRoot, java.nio.file.LinkOption.NOFOLLOW_LINKS)) deleteTree(jobRoot);
		ExistingSnapshot.Lease existing = ExistingSnapshot.acquire(worldRoot);
		try {
			Files.createDirectories(jobRoot.resolve(".littlechemistry"));
			for (String directory : SOURCE_DIRECTORIES) Files.createDirectories(jobRoot.resolve(directory));
			linkExisting(jobRoot, existing);
			copyReferenceIndexes(referenceRoot, jobRoot.resolve("reference"),
					com.yeyito.littlechemistry.host.LcRuntime.hostOrFallback(definition.host()));
			String category = category(definition.type());
			for (String directory : SOURCE_DIRECTORIES) {
				Path published = worldRoot.resolve(directory).resolve(definition.name());
				if (Files.isDirectory(published)) {
					copyTree(published, jobRoot.resolve(directory).resolve(definition.name()), MAX_PUBLISHED_FILES,
							MAX_PUBLISHED_BYTES);
				}
			}
			// The catalog's behavior source is canonical; the published file may predate a previous repair.
			writeText(jobRoot.resolve(category).resolve(definition.name()).resolve("GeneratedBehaviorImpl.java"),
					DynamicBehaviorSource.behaviorPart(definition.behaviorSource()) + "\n");
			return new GenerationWorkspace(worldRoot, jobRoot, referenceRoot, "repair-" + UUID.randomUUID(), existing);
		} catch (IOException | RuntimeException failure) {
			existing.close();
			throw failure;
		}
	}

	Path root() {
		return jobRoot;
	}

	/**
	 * Bundles the {@code helpers.<id>} classes a behavior imports (its own under {@code moduleRoot}, or an ingredient's
	 * under {@code existing/}), transitively, into the behavior source that is compiled and stored.
	 */
	String bundleHelpers(String behavior, Path moduleRoot) throws IOException {
		Pattern reference = Pattern.compile("\\bhelpers\\.([a-z0-9_]+)\\b");
		Pattern declaration = Pattern.compile("(?m)^\\s*package\\s+([A-Za-z_$][A-Za-z0-9_$.]*)\\s*;");
		List<DynamicBehaviorSource.HelperUnit> units = new ArrayList<>();
		Set<String> seen = new java.util.HashSet<>();
		java.util.ArrayDeque<String> texts = new java.util.ArrayDeque<>(List.of(behavior));
		while (!texts.isEmpty()) {
			Matcher matcher = reference.matcher(texts.removeFirst());
			while (matcher.find()) {
				String id = matcher.group(1);
				if (!seen.add(id)) continue;
				for (Path root : List.of(moduleRoot, existingRoot())) {
					Path directory = root.resolve("helpers").resolve(id);
					if (!Files.isDirectory(directory)) continue;
					try (var files = Files.list(directory)) {
						for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
							String text = Files.readString(file, StandardCharsets.UTF_8);
							var declared = declaration.matcher(text);
							if (!declared.find() || !declared.group(1).equals("helpers." + id)) continue;
							units.add(new DynamicBehaviorSource.HelperUnit(
									"helpers/" + id + "/" + file.getFileName(), text));
							texts.add(text);
						}
					}
					break;
				}
			}
		}
		return units.isEmpty() ? behavior : DynamicBehaviorSource.bundle(behavior, units);
	}

	Path worldRoot() {
		return worldRoot;
	}

	String jobId() {
		return jobId;
	}

	Path logsRoot() {
		return worldRoot.resolve("logs");
	}

	synchronized DynamicBehaviorCompiler.Compiled compileBehavior(String source) {
		String normalized = source == null ? "" : source.strip();
		if (cachedBehavior != null && cachedBehavior.source().equals(normalized)) return cachedBehavior;
		DynamicBehaviorCompiler.Compiled compiled = DynamicBehaviorCompiler.compile(source);
		cachedBehavior = compiled;
		return compiled;
	}

	Path resolve(String relative) {
		if (relative == null || relative.isBlank()) return jobRoot;
		Path path = jobRoot.resolve(relative).normalize();
		if (!path.startsWith(jobRoot)) throw new IllegalArgumentException("Path escapes the generation workspace");
		Path base = jobRoot;
		Path inside = jobRoot.relativize(path);
		// existing/ and .existing-sourcepath are the engine's own links to the shared snapshot.
		if (inside.getNameCount() > 0 && Set.of("existing", ".existing-sourcepath").contains(inside.getName(0).toString())) {
			base = inside.getName(0).toString().equals("existing") ? existingDirectory() : existingRoot();
			if (inside.getNameCount() == 1) return base;
			inside = inside.subpath(1, inside.getNameCount());
			path = base.resolve(inside);
		}
		Path current = base;
		for (Path segment : inside) {
			current = current.resolve(segment);
			if (Files.isSymbolicLink(current)) {
				throw new IllegalArgumentException("Symbolic links are not allowed in the generation workspace: "
						+ jobRoot.relativize(current));
			}
		}
		return path;
	}

	/** Whether this job's class index lists the class. */
	private boolean listed(String className) throws IOException {
		Path index = resolve("reference/classes/INDEX.txt");
		if (!Files.isRegularFile(index)) return true;
		for (String line : Files.readAllLines(index, StandardCharsets.UTF_8)) {
			if (line.endsWith("\t" + className)) return true;
		}
		return false;
	}

	void materializeReference(String relative) throws IOException {
		Path path = Path.of(relative).normalize();
		if (path.isAbsolute() || path.startsWith("..") || path.getNameCount() < 3
				|| !path.getName(0).toString().equals("reference")) return;
		String family = path.getName(1).toString();
		String nestedPath = path.subpath(2, path.getNameCount()).toString();
		String content;
		if (family.equals("classes") && relative.endsWith(".java")) {
			String className = nestedPath.replace(java.io.File.separatorChar, '.')
					.replace('/', '.').replace('\\', '.');
			className = className.substring(0, className.length() - ".java".length());
			// A class only serving a capability this job's host leaves out is not in its index: not there for it.
			if (HostText.hideable(className) && !listed(className)) return;
			content = JavaCodeInspector.decompile(className);
		} else if (family.equals("vanilla") && relative.endsWith(".json")) {
			content = MinecraftReferenceExporter.materialize(nestedPath);
		} else {
			return;
		}
		Path shared = referenceRoot.resolve(family).resolve(nestedPath);
		writeText(shared, content);
		writeText(resolve(relative), content);
	}

	Path snapshotModule(DynamicContentType type, String identifier) throws IOException {
		Path snapshot = jobRoot.resolve(".verification").resolve(UUID.randomUUID().toString());
		Files.createDirectories(snapshot);
		String primaryCategory = category(type);
		try {
			for (String directory : SOURCE_DIRECTORIES) {
				if (!directory.equals(primaryCategory) && !Set.of(
						"textures", "sounds", "particles", "workstations", "helpers").contains(directory)) continue;
				Path source = jobRoot.resolve(directory).resolve(identifier);
				if (!Files.isDirectory(source)) continue;
				copyTree(source, snapshot.resolve(directory).resolve(identifier),
						MAX_PUBLISHED_FILES, MAX_PUBLISHED_BYTES);
			}
			return snapshot;
		} catch (IOException | RuntimeException failure) {
			deleteTree(snapshot);
			throw failure;
		}
	}

	/** The compiler's source path of the world's other content (factories and helpers by package). */
	Path existingRoot() {
		return existing != null ? existing.sourcePath() : jobRoot.resolve(".existing-sourcepath");
	}

	/** The world's other content as the job's {@code existing/} shows it. */
	Path existingDirectory() {
		return existing != null ? existing.existing() : jobRoot.resolve("existing");
	}

	void deleteSnapshot(Path snapshot) {
		try {
			if (snapshot != null && snapshot.normalize().startsWith(jobRoot.resolve(".verification"))) deleteTree(snapshot);
		} catch (IOException ignored) {
		}
	}

	static String sourceDigest(Path sourceRoot) throws IOException {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			try (var paths = Files.walk(sourceRoot)) {
				for (Path file : paths.filter(Files::isRegularFile).filter(path -> {
					Path relative = sourceRoot.relativize(path);
					return relative.getNameCount() > 0
							&& SOURCE_DIRECTORIES.contains(relative.getName(0).toString());
				}).sorted().toList()) {
					Path relative = sourceRoot.relativize(file);
					digest.update(relative.toString().replace('\\', '/').getBytes(StandardCharsets.UTF_8));
					digest.update((byte) 0);
					digest.update(Files.readAllBytes(file));
					digest.update((byte) 0);
				}
			}
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException impossible) {
			throw new AssertionError(impossible);
		}
	}

	/** True when {@code identifier} already names content in this world or another job's staged result. */
	static boolean identifierTaken(Path worldRoot, String identifier) {
		synchronized (GenerationWorkspace.class) {
			if (DynamicContentCatalog.find(identifier) != null) return true;
			Set<String> reserved = RESERVED_IDENTIFIERS.get(worldRoot);
			return reserved != null && reserved.contains(identifier);
		}
	}

	void stage(WorkspaceGenerationVerifier.VerifiedGeneration verified) throws IOException {
		synchronized (GenerationWorkspace.class) {
			if (staged) return;
			String identifier = DynamicContentManager.normalizeIdentifier(verified.displayName());
			String primaryCategory = category(verified.type());
			Path verifiedSource = verified.sourceSnapshot();
			if (verifiedSource == null || !verifiedSource.normalize().startsWith(jobRoot.resolve(".verification"))
					|| !sourceDigest(verifiedSource).equals(verified.sourceDigest())) {
				throw new IOException("Verified source snapshot is missing or changed");
			}
			Set<String> reserved = RESERVED_IDENTIFIERS.computeIfAbsent(worldRoot, ignored -> new java.util.HashSet<>());
			if (DynamicContentCatalog.find(identifier) != null || !reserved.add(identifier)) {
				deleteSnapshot(verifiedSource);
				if (reserved.isEmpty()) RESERVED_IDENTIFIERS.remove(worldRoot);
				throw new IllegalArgumentException("Dynamic content ID '" + identifier
						+ "' already exists or is reserved by another generation job");
			}
			Path pendingRoot = worldRoot.resolve(".pending").resolve(UUID.randomUUID().toString());
			Files.createDirectories(pendingRoot);
			try {
				JsonObject manifest = new JsonObject();
				manifest.addProperty("type", verified.type().serializedName());
				manifest.addProperty("identifier", identifier);
				manifest.addProperty("sourceDigest", verified.sourceDigest());
				writeText(pendingRoot.resolve("manifest.json"), GSON.toJson(manifest));
				for (String directory : SOURCE_DIRECTORIES) {
					if (!directory.equals(primaryCategory) && !Set.of(
							"textures", "sounds", "particles", "workstations", "helpers").contains(directory)) continue;
					Path source = verifiedSource.resolve(directory).resolve(identifier);
					if (!Files.isDirectory(source)) continue;
					copyTree(source, pendingRoot.resolve(directory).resolve(identifier),
							MAX_PUBLISHED_FILES, MAX_PUBLISHED_BYTES);
				}
				if (!sourceDigest(pendingRoot).equals(verified.sourceDigest())) {
					throw new IOException("Staged source does not match the verified source digest");
				}
				PENDING_SOURCES.put(verified.content(), new PendingSource(
						pendingRoot, worldRoot, verified.type(), identifier, verified.compiledBehavior()));
				staged = true;
				deleteSnapshot(verifiedSource);
			} catch (IOException | RuntimeException failure) {
				deleteTree(pendingRoot);
				deleteSnapshot(verifiedSource);
				releaseReservation(worldRoot, identifier);
				throw failure;
			}
		}
	}

	/** Binds staged source to the exact immutable definition prepared for the server-thread commit. */
	public static void bindPending(com.yeyito.littlechemistry.content.GeneratedContentSpec generated,
			DynamicContentDefinition prepared) throws IOException {
		synchronized (GenerationWorkspace.class) {
			PendingSource pending = PENDING_SOURCES.get(generated);
			if (pending == null) return;
			if (pending.type() != prepared.type() || !pending.identifier().equals(prepared.name())) {
				throw new IOException("Verified source identity does not match the prepared definition");
			}
			Path manifestPath = pending.root().resolve("manifest.json");
			JsonObject manifest = com.google.gson.JsonParser.parseString(
					Files.readString(manifestPath, StandardCharsets.UTF_8)).getAsJsonObject();
			manifest.addProperty("definitionDigest", definitionDigest(prepared));
			writeText(manifestPath, GSON.toJson(manifest));
		}
	}

	/**
	 * Returns the behavior artifact already built by the asynchronous verifier.
	 *
	 * <p>Runtime content installation must not invoke ECJ again on the server thread. Content that did not come through
	 * the generation workspace has no staged artifact and is intentionally allowed to use the compiler fallback.</p>
	 */
	public static DynamicBehaviorCompiler.Compiled preparedBehavior(
			com.yeyito.littlechemistry.content.GeneratedContentSpec generated) {
		synchronized (GenerationWorkspace.class) {
			PendingSource pending = PENDING_SOURCES.get(generated);
			if (pending == null || pending.compiledBehavior() == null) return null;
			if (!pending.compiledBehavior().source().equals(generated.behaviorSource())) {
				throw new IllegalArgumentException("Staged behavior artifact does not match generated content");
			}
			return pending.compiledBehavior();
		}
	}

	/** Publishes a verified source branch only after its runtime definition has committed on the server thread. */
	public static void commitPending(com.yeyito.littlechemistry.content.GeneratedContentSpec generated,
			DynamicContentDefinition committed) throws IOException {
		synchronized (GenerationWorkspace.class) {
			PendingSource pending = PENDING_SOURCES.remove(generated);
			if (pending == null) return;
			boolean identityMatches = pending.type() == committed.type()
					&& pending.identifier().equals(committed.name());
				try {
					if (!identityMatches) {
						throw new IOException("Verified source identity does not match the committed definition");
					}
					JsonObject manifest = com.google.gson.JsonParser.parseString(Files.readString(
							pending.root().resolve("manifest.json"), StandardCharsets.UTF_8)).getAsJsonObject();
					String expectedDefinitionDigest = manifest.has("definitionDigest")
							? manifest.get("definitionDigest").getAsString() : "";
					if (!expectedDefinitionDigest.equals(definitionDigest(committed))) {
						throw new IOException("Pending source is not bound to the committed definition");
					}
					publishPendingTree(pending);
				deleteTree(pending.root());
			} finally {
				if (!identityMatches) deleteTree(pending.root());
				releaseReservation(pending.worldRoot(), pending.identifier());
			}
		}
	}

	public static void discardPending(com.yeyito.littlechemistry.content.GeneratedContentSpec generated) {
		synchronized (GenerationWorkspace.class) {
			PendingSource pending = PENDING_SOURCES.remove(generated);
			if (pending == null) return;
			try {
				deleteTree(pending.root());
			} catch (IOException ignored) {
			} finally {
				releaseReservation(pending.worldRoot(), pending.identifier());
			}
		}
	}

	private static void releaseReservation(Path worldRoot, String identifier) {
		Set<String> reserved = RESERVED_IDENTIFIERS.get(worldRoot);
		if (reserved == null) return;
		reserved.remove(identifier);
		if (reserved.isEmpty()) RESERVED_IDENTIFIERS.remove(worldRoot);
	}

	public static void discardPendingForWorld(Path requestedWorldRoot) {
		synchronized (GenerationWorkspace.class) {
			Path worldRoot = requestedWorldRoot.toAbsolutePath().normalize();
			List<com.yeyito.littlechemistry.content.GeneratedContentSpec> stale = PENDING_SOURCES.entrySet().stream()
					.filter(entry -> entry.getValue().worldRoot().equals(worldRoot))
					.map(java.util.Map.Entry::getKey).toList();
			for (com.yeyito.littlechemistry.content.GeneratedContentSpec generated : stale) discardPending(generated);
			RESERVED_IDENTIFIERS.remove(worldRoot);
		}
	}

	@Override
	public void close() {
		try {
			if (!kept) deleteTree(jobRoot);
			else if (!linksDroppedBeforeWorldOpens) unlinkExisting(jobRoot);
		} catch (IOException ignored) {
		} finally {
			if (existing != null) existing.close();
		}
	}

	/** Creates the persistent per-world source layout and exports the current catalog without starting an AI job. */
	public static void initialize(Path requestedWorldRoot, List<DynamicContentDefinition> definitions) throws IOException {
		initialize(requestedWorldRoot, definitions, java.util.Map.of());
	}

	public static void initialize(Path requestedWorldRoot, List<DynamicContentDefinition> definitions,
			java.util.Map<String, java.util.Set<String>> recoveryDefinitionDigests) throws IOException {
		Path worldRoot = requestedWorldRoot.toAbsolutePath().normalize();
		Files.createDirectories(worldRoot);
		deleteJobsExcept(worldRoot.resolve(".jobs"),
				GenerationJob.workspacesInUse(GenerationJob.directoryForWorkspaceRoot(worldRoot)));
		ExistingSnapshot.reset(worldRoot);
		for (String directory : SOURCE_DIRECTORIES) Files.createDirectories(worldRoot.resolve(directory));
		recoverPending(worldRoot, definitions, recoveryDefinitionDigests);
		// Unchanged textures keep their PNGs: re-rendering every definition's PNGs at each start took ~10 s of the
		// server thread for a 400-invention world. PNG_EXPORT_VERSION re-renders them all when the rendering changes.
		for (DynamicContentDefinition definition : definitions) exportDefinition(worldRoot, definition, true);
	}

	/** Bump when exported texture PNGs change, so every world re-renders them once at its next load. */
	private static final int PNG_EXPORT_VERSION = 1;
	private static final String PNG_EXPORT_MARKER = ".png-export-v" + PNG_EXPORT_VERSION;

	private static void publishPendingTree(PendingSource pending) throws IOException {
		long[] totals = {0L, 0L};
		for (String directory : SOURCE_DIRECTORIES) {
			Path source = pending.root().resolve(directory).resolve(pending.identifier());
			if (!Files.isDirectory(source)) continue;
			mergeTree(source, pending.worldRoot().resolve(directory).resolve(pending.identifier()), totals);
		}
	}

	private static void recoverPending(Path worldRoot, List<DynamicContentDefinition> definitions,
			java.util.Map<String, java.util.Set<String>> recoveryDefinitionDigests) throws IOException {
		Path pendingDirectory = worldRoot.resolve(".pending");
		if (!Files.isDirectory(pendingDirectory)) return;
		java.util.Map<String, DynamicContentDefinition> byName = definitions.stream().collect(
				java.util.stream.Collectors.toUnmodifiableMap(DynamicContentDefinition::name, value -> value));
		try (var paths = Files.list(pendingDirectory)) {
			for (Path pendingRoot : paths.filter(Files::isDirectory).toList()) {
				boolean committedJournal = false;
				try {
					JsonObject manifest = com.google.gson.JsonParser.parseString(
							Files.readString(pendingRoot.resolve("manifest.json"), StandardCharsets.UTF_8)).getAsJsonObject();
						String identifier = manifest.get("identifier").getAsString();
						String expectedDigest = manifest.get("sourceDigest").getAsString();
						String expectedDefinitionDigest = manifest.get("definitionDigest").getAsString();
						DynamicContentType type = DynamicContentType.fromSerializedName(manifest.get("type").getAsString());
						DynamicContentDefinition definition = byName.get(identifier);
						committedJournal = definition != null && definition.type() == type
								&& expectedDigest.matches("[a-f0-9]{64}")
								&& expectedDigest.equals(sourceDigest(pendingRoot))
							&& expectedDefinitionDigest.matches("[a-f0-9]{64}")
							&& (recoveryDefinitionDigests.getOrDefault(identifier, java.util.Set.of())
									.contains(expectedDefinitionDigest)
							|| matchesCompatibleDefinitionDigest(expectedDefinitionDigest, definition));
					if (committedJournal) {
							publishPendingTree(new PendingSource(pendingRoot, worldRoot, type, identifier, null));
					}
				} catch (RuntimeException ignored) {
					// A malformed or uncommitted journal is discarded below.
				} catch (IOException publishFailure) {
					if (committedJournal) throw publishFailure;
				} finally {
					if (!committedJournal) deleteTree(pendingRoot);
				}
				if (committedJournal) deleteTree(pendingRoot);
			}
		}
		Files.deleteIfExists(pendingDirectory);
	}

	/** Exports one committed definition; texture PNGs are re-rendered only when its textures changed. */
	public static void exportDefinition(Path requestedWorldRoot, DynamicContentDefinition definition) throws IOException {
		exportDefinition(requestedWorldRoot, definition, true);
	}

	private static void exportDefinition(Path requestedWorldRoot, DynamicContentDefinition definition,
			boolean reuseUnchangedTextures) throws IOException {
		Path worldRoot = requestedWorldRoot.toAbsolutePath().normalize();
		String category = category(definition.type());
		Path content = worldRoot.resolve(category).resolve(definition.name());
		Files.createDirectories(content);
		JsonObject canonical = DynamicContentJson.encodeDefinition(definition);
		// Persistence retains the legacy recipeSystemPrompt key for world/digest compatibility, but the model-facing
		// source workspace exposes the value under its actual user-level meaning.
		if (canonical.get("workstation") instanceof JsonObject workstation
				&& workstation.has("recipeSystemPrompt")) {
			workstation.add("recipePolicy", workstation.remove("recipeSystemPrompt"));
		}
		writeText(content.resolve("definition.json"), GSON.toJson(canonical));
		writeText(content.resolve("GeneratedBehaviorImpl.java"),
				DynamicBehaviorSource.behaviorPart(definition.behaviorSource()) + "\n");
		for (DynamicBehaviorSource.HelperUnit helper : DynamicBehaviorSource.helperUnits(definition.behaviorSource())) {
			Path file = worldRoot.resolve(helper.path()).normalize();
			if (file.startsWith(worldRoot.resolve("helpers")) && !Files.exists(file)) writeText(file, helper.source() + "\n");
		}

		JsonObject textures = new JsonObject();
		if (canonical.has("texture")) textures.add("inventory", canonical.get("texture").deepCopy());
			if (canonical.has("armorDisplayTexture")) {
				textures.add("armorDisplay", canonical.get("armorDisplayTexture").deepCopy());
			}
			if (canonical.has("armorGeometry")) {
				textures.add("armorGeometry", canonical.get("armorGeometry").deepCopy());
			}
		if (canonical.has("blockModel")) {
			textures.add("blockModel", canonical.getAsJsonObject("blockModel").deepCopy());
		}
		if (canonical.has("entityModel")) {
			textures.add("entityModel", canonical.getAsJsonObject("entityModel").deepCopy());
		}
		Path textureDirectory = worldRoot.resolve("textures").resolve(definition.name());
		Files.createDirectories(textureDirectory);
		// Rendering the PNGs dominates a commit's export (on the server thread), and a behavior change leaves them as they
		// are. canonical.json and the export marker are written only after the PNGs, so a match means they exist in the
		// current rendering.
		String texturesJson = GSON.toJson(textures);
		Path texturesFile = textureDirectory.resolve("canonical.json");
		Path marker = textureDirectory.resolve("canonical").resolve(PNG_EXPORT_MARKER);
		if (!reuseUnchangedTextures || !Files.isRegularFile(marker)
				|| !Files.isRegularFile(texturesFile)
				|| !texturesJson.equals(Files.readString(texturesFile, StandardCharsets.UTF_8))) {
			exportTexturePngs(textureDirectory, definition);
			writeText(texturesFile, texturesJson);
			Files.createDirectories(marker.getParent());
			Files.writeString(marker, "");
		}

		Path particleDirectory = worldRoot.resolve("particles").resolve(definition.name());
		Files.createDirectories(particleDirectory);
		writeText(particleDirectory.resolve("canonical.json"), GSON.toJson(canonical.getAsJsonArray("customParticles")));
		if (canonical.has("workstation")) {
			Path workstation = worldRoot.resolve("workstations").resolve(definition.name());
			Files.createDirectories(workstation);
			writeText(workstation.resolve("canonical.json"), GSON.toJson(canonical.getAsJsonObject("workstation")));
		}
	}

	/** The definition's textures as PNGs under {@code canonical/}, so later jobs can look at earlier inventions. */
	private static void exportTexturePngs(Path textureDirectory, DynamicContentDefinition definition) throws IOException {
		Path root = textureDirectory.resolve("canonical");
		deleteTree(root);
		if (definition.texture() != null) png(root, "inventory", definition.texture());
		definition.itemVisuals().states().forEach(state -> png(root, "state_" + state.id(), state.texture()));
		if (definition.itemVisuals().heldModel() != null) {
			png(root, "held_skin", definition.itemVisuals().heldModel().skin().texture());
		}
		if (definition.armorDisplayTexture() != null) {
			var sheet = definition.armorDisplayTexture();
			ReferencePngs.write(root, "armor_layer", 64, 32, sheet.argb());
			for (var state : sheet.states()) {
				ReferencePngs.write(root, "armor_layer_" + state.name(), 64, 32, state.sheet().argb());
			}
		}
		if (definition.blockModel() != null) {
			definition.blockModel().textures().forEach(texture -> png(root, "block_" + texture.id(), texture.texture()));
		}
		if (definition.entityModel() != null) {
			definition.entityModel().textures().forEach(texture -> png(root, "entity_" + texture.id(), texture.texture()));
		}
	}

	private static void png(Path root, String name, com.yeyito.littlechemistry.content.DynamicTextureSpec texture) {
		try {
			ReferencePngs.write(root, name, texture.width(), texture.height(), texture.argb());
		} catch (IOException error) {
			throw new java.io.UncheckedIOException(error);
		}
	}

	public static void removeDefinitions(Path requestedWorldRoot, Set<String> names) {
		Path worldRoot = requestedWorldRoot.toAbsolutePath().normalize();
		for (String directory : SOURCE_DIRECTORIES) {
			for (String name : names) {
				try {
					deleteTree(worldRoot.resolve(directory).resolve(name));
				} catch (IOException ignored) {
				}
			}
		}
		Path pendingDirectory = worldRoot.resolve(".pending");
		if (Files.isDirectory(pendingDirectory)) {
			try (var paths = Files.list(pendingDirectory)) {
				for (Path pendingRoot : paths.filter(Files::isDirectory).toList()) {
					try {
						JsonObject manifest = com.google.gson.JsonParser.parseString(Files.readString(
								pendingRoot.resolve("manifest.json"), StandardCharsets.UTF_8)).getAsJsonObject();
						if (names.contains(manifest.get("identifier").getAsString())) deleteTree(pendingRoot);
					} catch (IOException | RuntimeException ignored) {
					}
				}
			} catch (IOException ignored) {
			}
		}
	}

	static String definitionDigest(DynamicContentDefinition definition) {
		return definitionDigest(DynamicContentJson.encodeDefinition(definition));
	}

	/** Digest used by format-19 journals, whose canonical descriptions contained five-word presentation breaks. */
	static String legacyDescriptionDefinitionDigest(DynamicContentDefinition definition) {
		JsonObject canonical = DynamicContentJson.encodeDefinition(definition);
		canonical.addProperty("description", legacyWrappedDescription(definition.description()));
		return definitionDigest(canonical);
	}

	/** Accepts journals written before player-facing names were separated mechanically from lowercase content IDs. */
	static boolean matchesCompatibleDefinitionDigest(String expected, DynamicContentDefinition definition) {
		if (expected.equals(definitionDigest(definition))
				|| expected.equals(legacyDescriptionDefinitionDigest(definition))) return true;
		String identifierStyle = DynamicContentManager.normalizeIdentifier(definition.displayName());
		String lowercaseStyle = definition.displayName().toLowerCase(java.util.Locale.ROOT);
		for (String legacyName : new java.util.LinkedHashSet<>(java.util.List.of(identifierStyle, lowercaseStyle))) {
			JsonObject canonical = DynamicContentJson.encodeDefinition(definition);
			canonical.addProperty("displayName", legacyName);
			if (expected.equals(definitionDigest(canonical))) return true;
			canonical.addProperty("description", legacyWrappedDescription(definition.description()));
			if (expected.equals(definitionDigest(canonical))) return true;
		}
		return false;
	}

	private static String definitionDigest(JsonObject canonicalDefinition) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] canonical = canonicalDefinition.toString().getBytes(StandardCharsets.UTF_8);
			return HexFormat.of().formatHex(digest.digest(canonical));
		} catch (NoSuchAlgorithmException impossible) {
			throw new AssertionError(impossible);
		}
	}

	private static String legacyWrappedDescription(String description) {
		if (description == null || description.isBlank()) return "";
		String[] words = description.strip().split("\\s+");
		StringBuilder wrapped = new StringBuilder(description.length());
		for (int index = 0; index < words.length; index++) {
			if (index > 0) wrapped.append(index % 5 == 0 ? '\n' : ' ');
			wrapped.append(words[index]);
		}
		return wrapped.toString();
	}

	static String category(DynamicContentType type) {
		return switch (type) {
			case BLOCK -> "blocks";
			case ITEM -> "items";
			case ARMOR -> "armors";
			case ENTITY -> "entities";
		};
	}

	static String javaPackageSegment(String identifier) {
		return "c_" + identifier;
	}

	static String className(String identifier) {
		return "C_" + identifier + "_Content";
	}

	static JsonObject encodeRequest(GenerationRequest request) {
		JsonObject encoded = new JsonObject();
		encoded.addProperty("mode", request.flexible() ? "recipe" : "fixed");
		if (request.flexible()) {
			encoded.addProperty("resultFile", ".littlechemistry/result.json");
			encoded.addProperty("allowedKinds", "item, block, workstation, helmet, chestplate, leggings, boots, entity");
			encoded.addProperty("allowedCapabilities", "ordinary, storage, projectile_weapon, fluid, enchantment, workstation, armor, entity");
		} else {
			encoded.addProperty("requestedKind", request.fixedType().serializedName());
			encoded.addProperty("requestedName", request.fixedDisplayName());
			encoded.addProperty("requestedOutputCount", request.fixedOutputCount());
			com.yeyito.littlechemistry.host.RuntimeHost host = request.runtimeHost();
			if (request.fixedType() == DynamicContentType.ITEM) {
				encoded.addProperty("resultFile", ".littlechemistry/result.json");
				encoded.addProperty("allowedKinds", "item");
				encoded.addProperty("allowedCapabilities", String.join(", ", HostCapabilities.capabilities(host, "item")));
			} else if (request.fixedType() == DynamicContentType.BLOCK) {
				encoded.addProperty("resultFile", ".littlechemistry/result.json");
				List<String> kinds = new ArrayList<>();
				List<String> capabilities = new ArrayList<>(HostCapabilities.capabilities(host, "block"));
				if (!capabilities.isEmpty()) kinds.add("block");
				if (host.allowsResult("workstation:workstation")) {
					kinds.add("workstation");
					capabilities.add("workstation");
				}
				encoded.addProperty("allowedKinds", String.join(", ", kinds));
				encoded.addProperty("allowedCapabilities", String.join(", ", capabilities));
			}
			if (request.fixedArmorSlot() != null) {
				encoded.addProperty("requestedArmorSlot", request.fixedArmorSlot().serializedName());
			}
			String id = DynamicContentManager.normalizeIdentifier(
					DynamicContentManager.normalizeDisplayName(request.fixedDisplayName()));
			String category = category(request.fixedType());
			String factory = className(id);
			encoded.addProperty("factoryClass", category + "." + javaPackageSegment(id) + "." + factory);
			encoded.addProperty("factoryFile", category + "/" + id + "/" + factory + ".java");
			encoded.addProperty("behaviorFile", category + "/" + id + "/GeneratedBehaviorImpl.java");
		}
		if (request.recipeContext() != null) encoded.add("recipe", request.recipeContext());
		if (!request.host().equals(com.yeyito.littlechemistry.runtime.Engine.NAMESPACE)) {
			encoded.addProperty("host", request.host());
		}
		if (!request.brief().isEmpty()) encoded.addProperty("brief", request.brief());
		// Workstation-specific natural-language policy belongs only in the API user query. Keep it out of workspace
		// metadata so policy delivery stays focused and occurs once.
		if (request.recipeDataSchema() != null) encoded.add("recipeDataSchema", request.recipeDataSchema());
		return encoded;
	}

	private static synchronized void prepareReference(Path referenceRoot) throws IOException {
		Path normalized = referenceRoot.toAbsolutePath().normalize();
		if (PREPARED_REFERENCE_ROOTS.contains(normalized)) return;
		try {
			Files.createDirectories(normalized.resolve("classes"));
			JavaCodeInspector.writeIndex(normalized.resolve("classes/INDEX.txt"));
			MinecraftReferenceExporter.writeIndex(normalized.resolve("vanilla"));
			writeText(normalized.resolve("API.md"), GenerationContracts.API_INDEX);
			for (GenerationContracts.Contract contract : GenerationContracts.documents()) {
				writeText(normalized.resolve(contract.path().substring("reference/".length())),
						HostText.render(referenceContent(contract), any -> true));
			}
			PREPARED_REFERENCE_ROOTS.add(normalized);
		} catch (IOException | RuntimeException failure) {
			PREPARED_REFERENCE_ROOTS.remove(normalized);
			throw failure;
		}
	}

	/** A contract's reference file as written for a host that offers everything, before {@link HostText} fits it. */
	static String referenceContent(GenerationContracts.Contract contract) {
		String content = contract.path().equals(GenerationContracts.LIVE_CONTRACT_PATH)
				? contract.content() + "\n" + ApiDigest.live() + "\n" : contract.content();
		if (contract.path().equals(GenerationContracts.EFFECTS_CONTRACT_PATH)) {
			content = contract.content() + "\n" + ApiDigest.effects() + "\n";
		}
		if (contract.path().equals(GenerationContracts.SOUNDS_CONTRACT_PATH)) {
			content = contract.content() + "\n" + ApiDigest.sounds() + "\n";
		}
		if (contract.path().equals(GenerationContracts.PLAYERS_CONTRACT_PATH)) {
			content = contract.content() + "\n" + ApiDigest.players() + "\n";
		}
		if (contract.path().equals(GenerationContracts.ABILITIES_CONTRACT_PATH)) {
			content = contract.content() + "\n" + ApiDigest.abilities() + "\n";
		}
		if (contract.path().equals(GenerationContracts.SCREENS_CONTRACT_PATH)) {
			content = contract.content() + "\n" + ApiDigest.screens() + "\n";
		}
		if (contract.path().equals(RenderFxContract.PATH)) {
			content = contract.content() + "\n" + ApiDigest.renderFx() + "\n";
		}
		return content;
	}

	private static void writeFixedSkeleton(Path root, GenerationRequest request) throws IOException {
		String id = DynamicContentManager.normalizeIdentifier(
				DynamicContentManager.normalizeDisplayName(request.fixedDisplayName()));
		writeSkeleton(root, request.fixedType(), id);
	}

	/**
	 * Writes the factory and behavior files for the chosen result where verify reads them, unless they already exist,
	 * and returns their workspace-relative paths. Models used to guess these (workstations/, c_<id>/, a package on the
	 * behavior), which cost a third of all "missing source" verify failures.
	 */
	static List<String> writeSkeleton(Path root, DynamicContentType type, String id) throws IOException {
		String category = category(type);
		String className = className(id);
		Path directory = root.resolve(category).resolve(id);
		Files.createDirectories(directory);
		Path factory = directory.resolve(className + ".java");
		Path behavior = directory.resolve("GeneratedBehaviorImpl.java");
		if (!Files.exists(factory)) writeText(factory, """
				package %s.%s;

				import com.yeyito.littlechemistry.ai.generation.GeneratedContentBuilder;
				import com.yeyito.littlechemistry.ai.generation.GeneratedContentFactory;
				import com.yeyito.littlechemistry.content.GeneratedContentSpec;

				public final class %s implements GeneratedContentFactory {
				    public %s() {}

				    @Override
				    public GeneratedContentSpec create(String behaviorSource) throws Exception {
				        // GeneratedContentBuilder.create()...build(behaviorSource): see the contract's signatures.
				        throw new UnsupportedOperationException("Implement the complete generated definition");
				    }
				}
				""".formatted(category, javaPackageSegment(id), className, className));
		if (!Files.exists(behavior)) writeText(behavior, """
				// Default package: GeneratedBehaviorImpl never has a package line.
				public final class GeneratedBehaviorImpl implements
				        com.yeyito.littlechemistry.behavior.DynamicBehavior {
				    public GeneratedBehaviorImpl() {}
				}
				""");
		for (String support : List.of("textures", "sounds", "particles", "helpers")) {
			Files.createDirectories(root.resolve(support).resolve(id));
		}
		return List.of(category + "/" + id + "/" + className + ".java", category + "/" + id + "/GeneratedBehaviorImpl.java");
	}

	/**
	 * The job's {@code reference/}: the world's shared indexes, the engine contracts this host is offered, its own
	 * contracts, and its API index (the engine's own, byte for byte, for a host that allows everything).
	 */
	private static void copyReferenceIndexes(Path source, Path destination,
			com.yeyito.littlechemistry.host.RuntimeHost host) throws IOException {
		Files.createDirectories(destination.resolve("classes"));
		Files.createDirectories(destination.resolve("vanilla"));
		Files.createDirectories(destination.resolve("contracts"));
		List<String> indexes = new ArrayList<>(List.of("classes/INDEX.txt", "vanilla/README.md",
				"vanilla/TEXTURES.txt", "vanilla/GUI_SPRITES.txt"));
		boolean engineIndex = host.allowsEverything() && host.generation().contracts().isEmpty();
		if (engineIndex) indexes.add("API.md");
		else writeText(destination.resolve("API.md"), HostCapabilities.apiIndex(host));
		List<GenerationContracts.Contract> contracts = GenerationContracts.documents().stream()
				.filter(contract -> HostCapabilities.offers(host, contract.path())).toList();
		// A host that offers everything copies the engine's contracts; others get them fitted to what they offer.
		if (engineIndex) contracts.forEach(contract -> indexes.add(contract.path().substring("reference/".length())));
		for (String relative : indexes) {
			Path input = source.resolve(relative);
			Path output = destination.resolve(relative);
			Files.createDirectories(output.getParent());
			Files.copy(input, output, StandardCopyOption.REPLACE_EXISTING);
		}
		if (!engineIndex) {
			Path classIndex = destination.resolve("classes/INDEX.txt");
			writeText(classIndex, HostText.classIndex(Files.readString(classIndex, StandardCharsets.UTF_8),
					host::allowsContract));
			for (GenerationContracts.Contract contract : contracts) {
				writeText(destination.resolve(contract.path().substring("reference/".length())),
						HostText.render(referenceContent(contract), host::allowsContract));
			}
		}
		for (com.yeyito.littlechemistry.host.HostContract contract : host.generation().contracts()) {
			writeText(destination.resolve("contracts").resolve(contract.file()), contract.content());
		}
	}

	private static void copyTree(Path source, Path destination, int maxFiles, long maxBytes) throws IOException {
		long[] totals = {0L, 0L};
		if (!Files.exists(source)) return;
		Files.walkFileTree(source, new SimpleFileVisitor<>() {
			@Override public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes)
					throws IOException {
				Files.createDirectories(destination.resolve(source.relativize(directory).toString()));
				return FileVisitResult.CONTINUE;
			}

			@Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
				if (Files.isSymbolicLink(file)) throw new IOException("Symbolic links are not allowed: " + file);
				totals[0]++;
				totals[1] += attributes.size();
				if (totals[0] > maxFiles || totals[1] > maxBytes) {
					throw new IOException("Generation workspace snapshot exceeds its bounded size");
				}
				Path target = destination.resolve(source.relativize(file).toString());
				Files.createDirectories(target.getParent());
				Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
				return FileVisitResult.CONTINUE;
			}
		});
	}

	private static void mergeTree(Path source, Path destination, long[] totals) throws IOException {
		Files.walkFileTree(source, new SimpleFileVisitor<>() {
			@Override public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes)
					throws IOException {
				Files.createDirectories(destination.resolve(source.relativize(directory).toString()));
				return FileVisitResult.CONTINUE;
			}

			@Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
				if (Files.isSymbolicLink(file)) throw new IOException("Symbolic links are not allowed: " + file);
				totals[0]++;
				totals[1] += attributes.size();
				if (totals[0] > MAX_PUBLISHED_FILES || totals[1] > MAX_PUBLISHED_BYTES) {
					throw new IOException("Generated source exceeds the publish size limit");
				}
				Path target = destination.resolve(source.relativize(file).toString());
				Files.createDirectories(target.getParent());
				Path temporary = target.resolveSibling(target.getFileName() + ".tmp-" + UUID.randomUUID());
				Files.copy(file, temporary, StandardCopyOption.REPLACE_EXISTING);
				Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
				return FileVisitResult.CONTINUE;
			}
		});
	}

	private static void writeText(Path path, String text) throws IOException {
		Files.createDirectories(path.getParent());
		Path temporary = path.resolveSibling(path.getFileName() + ".tmp-" + UUID.randomUUID());
		Files.writeString(temporary, text, StandardCharsets.UTF_8);
		Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
	}

	/**
	 * Set when this process drops job links before its world is opened ({@link #unlinkJobsBeforeWorldOpens}, a
	 * dedicated server): a kept job then keeps its links while the server is down, for the turn that is still running.
	 */
	static volatile boolean linksDroppedBeforeWorldOpens;

	/**
	 * Removes a kept job's links to the world's snapshot. Minecraft refuses to open a world that contains symbolic
	 * links, and {@link #reopen} links the job again after the world is open.
	 */
	static void unlinkExisting(Path jobRoot) throws IOException {
		for (String name : List.of("existing", ".existing-sourcepath")) {
			Path link = jobRoot.resolve(name);
			if (Files.isSymbolicLink(link)) Files.delete(link);
		}
	}

	/**
	 * Removes every job's snapshot links in a world's generation workspace before Minecraft validates the world (a
	 * server stopped or crashed with jobs in flight leaves them; Minecraft then refuses to start).
	 */
	public static void unlinkJobsBeforeWorldOpens(Path generationWorkspaceRoot) {
		Path jobs = generationWorkspaceRoot.resolve(".jobs");
		if (!Files.isDirectory(jobs, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;
		try (var children = Files.list(jobs)) {
			for (Path job : children.toList()) {
				if (Files.isDirectory(job, java.nio.file.LinkOption.NOFOLLOW_LINKS)) unlinkExisting(job);
			}
		} catch (IOException ignored) {
			// The world's own validation reports what is left.
		}
	}

	/** Deletes the job directories of earlier processes except the ones journaled jobs will carry on in. */
	static void deleteJobsExcept(Path jobs, Set<Path> kept) throws IOException {
		if (!Files.isDirectory(jobs, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
			deleteTree(jobs);
			return;
		}
		try (var children = Files.list(jobs)) {
			for (Path child : children.toList()) {
				if (!kept.contains(child.toAbsolutePath().normalize())) deleteTree(child);
			}
		}
	}

	private static void deleteTree(Path root) throws IOException {
		if (!Files.exists(root)) return;
		Files.walkFileTree(root, new SimpleFileVisitor<>() {
			@Override public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
				Files.deleteIfExists(file);
				return FileVisitResult.CONTINUE;
			}

			@Override public FileVisitResult postVisitDirectory(Path directory, IOException error) throws IOException {
				if (error != null) throw error;
				Files.deleteIfExists(directory);
				return FileVisitResult.CONTINUE;
			}
		});
	}

	private record PendingSource(Path root, Path worldRoot, DynamicContentType type, String identifier,
			DynamicBehaviorCompiler.Compiled compiledBehavior) {
	}

}
