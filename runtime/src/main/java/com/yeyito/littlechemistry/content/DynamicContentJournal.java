package com.yeyito.littlechemistry.content;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Commits that dynamic-content.json may not hold yet. The catalog file is rewritten off the server thread, so each
 * commit first lands here as its small delta document (synced to disk); startup replays entries past the catalog's
 * revision and the writer drops entries once a catalog containing them is on disk. A crash therefore loses no commit.
 */
final class DynamicContentJournal {
	private static final Logger LOGGER = LoggerFactory.getLogger(DynamicContentJournal.class);
	private static final Pattern ENTRY_NAME = Pattern.compile("(\\d{1,19})\\.json");

	private final Path directory;

	DynamicContentJournal(Path directory) {
		this.directory = directory;
	}

	Path directory() {
		return directory;
	}

	void append(long revision, byte[] delta) throws IOException {
		Files.createDirectories(directory);
		Path entry = directory.resolve(fileName(revision));
		Path temporary = directory.resolve(fileName(revision) + ".tmp");
		try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.CREATE,
				StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
			ByteBuffer buffer = ByteBuffer.wrap(delta);
			while (buffer.hasRemaining()) channel.write(buffer);
			channel.force(true);
		}
		try {
			Files.move(temporary, entry, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException ignored) {
			Files.move(temporary, entry, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	/** Entries in revision order; leftover temporary files from an interrupted append are ignored. */
	List<Entry> entries() throws IOException {
		if (!Files.isDirectory(directory)) return List.of();
		List<Entry> entries = new ArrayList<>();
		try (var paths = Files.list(directory)) {
			for (Path path : paths.filter(Files::isRegularFile).toList()) {
				Matcher matcher = ENTRY_NAME.matcher(path.getFileName().toString());
				if (!matcher.matches()) continue;
				try {
					entries.add(new Entry(Long.parseLong(matcher.group(1)), path));
				} catch (NumberFormatException ignored) {
				}
			}
		}
		entries.sort(Comparator.comparingLong(Entry::revision));
		return entries;
	}

	/**
	 * Forgets every commit up to {@code revision}, which a durable catalog file now contains. Runs on the writer thread
	 * while the server thread may be appending, so it touches only finished entries, never temporaries or the directory.
	 */
	void deleteThrough(long revision) {
		try {
			for (Entry entry : entries()) {
				if (entry.revision() <= revision) Files.deleteIfExists(entry.path());
			}
		} catch (IOException error) {
			LOGGER.warn("Could not prune the dynamic content journal through revision {}", revision, error);
		}
	}

	/** Removes interrupted appends and the empty directory; only while nothing else uses the journal. */
	void tidy() {
		if (!Files.isDirectory(directory)) return;
		try {
			try (var paths = Files.list(directory)) {
				for (Path path : paths.filter(path -> path.getFileName().toString().endsWith(".tmp")).toList()) {
					Files.deleteIfExists(path);
				}
			}
			Files.deleteIfExists(directory);
		} catch (java.nio.file.DirectoryNotEmptyException ignored) {
		} catch (IOException error) {
			LOGGER.warn("Could not tidy the dynamic content journal", error);
		}
	}

	/** Moves entries that could not be replayed out of the way, so new commits never collide with them. */
	Path quarantine(List<Entry> entries) throws IOException {
		Path destination = directory.resolveSibling(directory.getFileName() + ".unreplayed-" + System.currentTimeMillis());
		Files.createDirectories(destination);
		for (Entry entry : entries) {
			Files.move(entry.path(), destination.resolve(entry.path().getFileName()), StandardCopyOption.REPLACE_EXISTING);
		}
		return destination;
	}

	private static String fileName(long revision) {
		return String.format(java.util.Locale.ROOT, "%019d.json", revision);
	}

	record Entry(long revision, Path path) {
		byte[] read() throws IOException {
			return Files.readAllBytes(path);
		}
	}
}
