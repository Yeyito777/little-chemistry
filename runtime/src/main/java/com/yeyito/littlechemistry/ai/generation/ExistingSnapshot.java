package com.yeyito.littlechemistry.ai.generation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One world's generated sources as a read-only snapshot shared by every job that starts while they are unchanged, under
 * {@code <world>/.snapshots/<fingerprint>/} ({@code existing/} plus the {@code sourcepath/} the compiler reads). Jobs
 * link to it instead of copying the whole world (Dec 2026: 76 MB, 7,400 files per job). A new snapshot after a catalog
 * change hard-links every file the previous one already has unchanged (same path, size, modification time, and
 * file key) and
 * copies only the rest. Snapshot files are the snapshot's own (never links to the live world files, which keep
 * changing), are made read-only, and stay until no job uses them and a newer snapshot exists.
 */
final class ExistingSnapshot {
	static final String DIRECTORY = ".snapshots";
	private static final int MAX_FILES = 200_000;
	private static final long MAX_BYTES = 2L * 1024L * 1024L * 1024L;
	private static final Pattern PACKAGE = Pattern.compile("(?m)^\\s*package\\s+([A-Za-z_$][A-Za-z0-9_$.]*)\\s*;");
	private static final Map<Path, World> WORLDS = new HashMap<>();
	/** Deletes retired snapshots off the job-start path (7,400 unlinks for a 400-invention world). */
	private static final java.util.concurrent.ExecutorService CLEANUP =
			java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
				Thread thread = new Thread(runnable, "Little Chemistry snapshot cleanup");
				thread.setDaemon(true);
				thread.setPriority(Thread.MIN_PRIORITY);
				return thread;
			});

	private ExistingSnapshot() {
	}

	/** A job's hold on one snapshot; closing it lets the snapshot be deleted once it is no longer the newest. */
	static final class Lease implements AutoCloseable {
		private final World world;
		private final Snapshot snapshot;
		private boolean closed;

		private Lease(World world, Snapshot snapshot) {
			this.world = world;
			this.snapshot = snapshot;
		}

		Path existing() {
			return snapshot.root.resolve("existing");
		}

		Path sourcePath() {
			return snapshot.root.resolve("sourcepath");
		}

		@Override
		public void close() {
			synchronized (ExistingSnapshot.class) {
				if (closed) return;
				closed = true;
				snapshot.users--;
				world.collect();
			}
		}
	}

	private static final class Snapshot {
		final Path root;
		final String fingerprint;
		/** Relative path -> size and modification time of the world file it was made from. */
		final Map<String, Stamp> files;
		/** Relative path of each factory/helper source -> its package, or "" when it declares none. */
		final Map<String, String> packages;
		int users;

		Snapshot(Path root, String fingerprint, Map<String, Stamp> files, Map<String, String> packages) {
			this.root = root;
			this.fingerprint = fingerprint;
			this.files = files;
			this.packages = packages;
		}
	}

	/** A world file's identity: a writer that replaces it (temporary file + rename) changes its file key. */
	private record Stamp(long size, long modifiedNanos, String fileKey) {
	}

	private static final class World {
		final Path root;
		Snapshot newest;
		final java.util.List<Snapshot> all = new java.util.ArrayList<>();

		World(Path root) {
			this.root = root;
		}

		/** Deletes every snapshot no job uses, except the newest (the next job will likely want it). */
		void collect() {
			for (var iterator = all.iterator(); iterator.hasNext(); ) {
				Snapshot snapshot = iterator.next();
				if (snapshot == newest || snapshot.users > 0) continue;
				iterator.remove();
				CLEANUP.execute(() -> deleteQuietly(snapshot.root));
			}
		}
	}

	/** Forgets and deletes a world's snapshots (world load: nothing uses them, and the export rewrote every file). */
	static void reset(Path worldRoot) throws IOException {
		synchronized (ExistingSnapshot.class) {
			WORLDS.remove(worldRoot);
			deleteTree(worldRoot.resolve(DIRECTORY));
		}
	}

	/** The snapshot of the world's current sources, building it if the sources changed since the newest one. */
	static Lease acquire(Path worldRoot) throws IOException {
		synchronized (ExistingSnapshot.class) {
			World world = WORLDS.computeIfAbsent(worldRoot, World::new);
			Map<String, Stamp> current = scan(worldRoot);
			String traits = com.yeyito.littlechemistry.trait.TraitWorkspace.document()
					+ com.yeyito.littlechemistry.modifier.ModifierWorkspace.document();
			String fingerprint = fingerprint(current, traits);
			Snapshot snapshot = world.newest != null && world.newest.fingerprint.equals(fingerprint)
					? world.newest : null;
			if (snapshot == null) {
				snapshot = build(world, current, fingerprint, traits);
				world.all.add(snapshot);
				// A source file that changed while it was copied leaves the snapshot under a fingerprint it no longer
				// matches; it still serves this job, and the next job builds a fresh one.
				world.newest = fingerprint.equals(fingerprint(scan(worldRoot), traits)) ? snapshot : null;
			}
			snapshot.users++;
			Lease lease = new Lease(world, snapshot);
			world.collect();
			return lease;
		}
	}

	private static Snapshot build(World world, Map<String, Stamp> current, String fingerprint, String traits)
			throws IOException {
		Path root = world.root.resolve(DIRECTORY).resolve(fingerprint.substring(0, 16) + "-" + UUID.randomUUID());
		Snapshot previous = world.newest;
		if (previous == null) {
			// Reuse whichever live snapshot is most recent, e.g. after one that went stale mid-copy.
			for (Snapshot candidate : world.all) previous = candidate;
		}
		long bytes = 0;
		Map<String, Stamp> copied = new java.util.TreeMap<>();
		Map<String, String> packages = new HashMap<>();
		try {
			Path existing = root.resolve("existing");
			Path sourcePath = root.resolve("sourcepath");
			Files.createDirectories(existing);
			Files.createDirectories(sourcePath);
			for (String directory : GenerationWorkspace.SOURCE_DIRECTORIES) {
				Files.createDirectories(existing.resolve(directory));
			}
			java.util.Set<Path> directories = new java.util.HashSet<>();
			for (Map.Entry<String, Stamp> entry : current.entrySet()) {
				String relative = entry.getKey();
				bytes += entry.getValue().size();
				if (bytes > MAX_BYTES) throw new IOException("The world's generated sources exceed " + MAX_BYTES + " bytes");
				Path target = existing.resolve(relative);
				if (directories.add(target.getParent())) Files.createDirectories(target.getParent());
				boolean unchanged = previous != null && entry.getValue().equals(previous.files.get(relative));
				if (unchanged) {
					Files.createLink(target, previous.root.resolve("existing").resolve(relative));
				} else {
					try {
						Files.copy(world.root.resolve(relative), target);
					} catch (java.nio.file.NoSuchFileException deleted) {
						continue; // Deleted since the scan; the snapshot is then not reused (fingerprint check).
					}
					target.toFile().setWritable(false, false);
				}
				copied.put(relative, entry.getValue());
				// The compiler's source path: every factory/helper class by package (not the per-content behavior,
				// which has no package and the same name everywhere).
				if (relative.endsWith(".java") && !relative.endsWith("/GeneratedBehaviorImpl.java")) {
					String declaredPackage = unchanged ? previous.packages.get(relative) : null;
					if (declaredPackage == null) {
						Matcher declared = PACKAGE.matcher(Files.readString(target, StandardCharsets.UTF_8));
						declaredPackage = declared.find() ? declared.group(1) : "";
					}
					packages.put(relative, declaredPackage);
					if (!declaredPackage.isEmpty()) {
						Path link = sourcePath.resolve(declaredPackage.replace('.', '/'))
								.resolve(target.getFileName().toString());
						if (directories.add(link.getParent())) Files.createDirectories(link.getParent());
						Files.deleteIfExists(link);
						Files.createLink(link, target);
					}
				}
			}
			// The world's shared trait vocabulary (catalog data, not a source file; part of the fingerprint).
			Path traitsFile = existing.resolve(com.yeyito.littlechemistry.trait.TraitWorkspace.FILE);
			Files.writeString(traitsFile, com.yeyito.littlechemistry.trait.TraitWorkspace.document(), StandardCharsets.UTF_8);
			traitsFile.toFile().setWritable(false, false);
			// The world's modifiers (hosts' hand-made and invented; catalog data like traits).
			Path modifiersFile = existing.resolve(com.yeyito.littlechemistry.modifier.ModifierWorkspace.FILE);
			Files.writeString(modifiersFile, com.yeyito.littlechemistry.modifier.ModifierWorkspace.document(),
					StandardCharsets.UTF_8);
			modifiersFile.toFile().setWritable(false, false);
			return new Snapshot(root, fingerprint, copied, packages);
		} catch (IOException | RuntimeException failure) {
			deleteQuietly(root);
			throw failure;
		}
	}

	/** Every regular file of the world's source directories with its size and modification time, by relative path. */
	private static Map<String, Stamp> scan(Path worldRoot) throws IOException {
		Map<String, Stamp> files = new java.util.TreeMap<>();
		for (String directory : GenerationWorkspace.SOURCE_DIRECTORIES) {
			Path start = worldRoot.resolve(directory);
			if (!Files.isDirectory(start, LinkOption.NOFOLLOW_LINKS)) continue;
			Files.walkFileTree(start, new SimpleFileVisitor<>() {
				@Override
				public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
					if (attributes.isSymbolicLink()) throw new IOException("Symbolic links are not allowed: " + file);
					if (!attributes.isRegularFile()) return FileVisitResult.CONTINUE;
					// Another writer's temporary file (renamed into place when complete) is not part of the source.
					if (file.getFileName().toString().contains(".tmp-")) return FileVisitResult.CONTINUE;
					if (files.size() >= MAX_FILES) {
						throw new IOException("The world's generated sources exceed " + MAX_FILES + " files");
					}
					java.time.Instant modified = attributes.lastModifiedTime().toInstant();
					files.put(worldRoot.relativize(file).toString().replace('\\', '/'), new Stamp(attributes.size(),
							modified.getEpochSecond() * 1_000_000_000L + modified.getNano(),
							String.valueOf(attributes.fileKey())));
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult visitFileFailed(Path file, IOException error) throws IOException {
					// A file renamed away (replaced) between listing and reading.
					if (error instanceof java.nio.file.NoSuchFileException) return FileVisitResult.CONTINUE;
					throw error;
				}
			});
		}
		return files;
	}

	private static String fingerprint(Map<String, Stamp> files, String traits) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			for (Map.Entry<String, Stamp> entry : files.entrySet()) {
				digest.update(entry.getKey().getBytes(StandardCharsets.UTF_8));
				digest.update((byte) 0);
				digest.update(Long.toString(entry.getValue().size()).getBytes(StandardCharsets.UTF_8));
				digest.update((byte) ':');
				digest.update(Long.toString(entry.getValue().modifiedNanos()).getBytes(StandardCharsets.UTF_8));
				digest.update((byte) ':');
				digest.update(entry.getValue().fileKey().getBytes(StandardCharsets.UTF_8));
				digest.update((byte) 0);
			}
			digest.update(traits.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest.digest());
		} catch (NoSuchAlgorithmException impossible) {
			throw new AssertionError(impossible);
		}
	}

	private static void deleteQuietly(Path root) {
		try {
			deleteTree(root);
		} catch (IOException ignored) {
			// A later reset or world load removes it.
		}
	}

	private static void deleteTree(Path root) throws IOException {
		if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return;
		Files.walkFileTree(root, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
				try {
					Files.deleteIfExists(file);
				} catch (java.nio.file.AccessDeniedException readOnly) {
					// Windows refuses to delete a read-only file.
					file.toFile().setWritable(true);
					Files.deleteIfExists(file);
				}
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFileFailed(Path file, IOException error) throws IOException {
				// The background cleanup and a world reset may delete the same tree.
				if (error instanceof java.nio.file.NoSuchFileException) return FileVisitResult.CONTINUE;
				throw error;
			}

			@Override
			public FileVisitResult postVisitDirectory(Path directory, IOException error) throws IOException {
				if (error != null && !(error instanceof java.nio.file.NoSuchFileException)) throw error;
				Files.deleteIfExists(directory);
				return FileVisitResult.CONTINUE;
			}
		});
	}
}
