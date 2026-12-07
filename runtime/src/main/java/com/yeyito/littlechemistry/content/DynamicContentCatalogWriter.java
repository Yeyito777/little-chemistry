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
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.LongConsumer;

/**
 * Rewrites dynamic-content.json on its own thread: encoding and writing the multi-megabyte catalog used to stall the
 * server thread on every commit. There is one writer per world, so writes never interleave; each replaces the file
 * atomically (written and synced beside it first) with the newest submitted revision, which contains every older
 * pending one. A failed write is retried until it or a newer one succeeds. Commits are journaled before they are
 * submitted, so even a crash before the write lands loses nothing.
 */
final class DynamicContentCatalogWriter implements AutoCloseable {
	private static final Logger LOGGER = LoggerFactory.getLogger(DynamicContentCatalogWriter.class);
	private static final long MAX_RETRY_DELAY_MILLIS = 30_000;

	interface Encoder {
		byte[] encode(long revision, List<DynamicContentDefinition> definitions);
	}

	private final Path dataFile;
	private final Encoder encoder;
	private final LongConsumer written;
	private final ExecutorService executor;
	private final Object lock = new Object();
	private Snapshot pending;
	private long submitted = Long.MIN_VALUE;
	private long durable = Long.MIN_VALUE;
	private boolean draining;
	private boolean closed;

	/** {@code written} runs on the writer thread once a revision is durably on disk, before flushes see it. */
	DynamicContentCatalogWriter(Path dataFile, Encoder encoder, LongConsumer written) {
		this.dataFile = dataFile;
		this.encoder = encoder;
		this.written = written;
		this.executor = Executors.newSingleThreadExecutor(runnable -> {
			Thread thread = new Thread(runnable, "Little Chemistry catalog writer");
			thread.setDaemon(true);
			return thread;
		});
	}

	/** Queues {@code definitions} (an immutable snapshot) as the catalog at {@code revision}. */
	void submit(long revision, List<DynamicContentDefinition> definitions) {
		synchronized (lock) {
			if (closed) throw new IllegalStateException("The dynamic content writer is closed");
			if (revision <= submitted) {
				throw new IllegalArgumentException("Catalog revision " + revision + " is not after " + submitted);
			}
			pending = new Snapshot(revision, List.copyOf(definitions));
			submitted = revision;
			if (!draining) {
				draining = true;
				executor.execute(this::drain);
			}
		}
	}

	/** Records that the catalog file already holds {@code revision} (loaded unchanged), so nothing needs writing. */
	void alreadyOnDisk(long revision) {
		synchronized (lock) {
			submitted = Math.max(submitted, revision);
			durable = Math.max(durable, revision);
			lock.notifyAll();
		}
	}

	/** The newest revision known to be on disk, or {@link Long#MIN_VALUE} before the first write. */
	long durableRevision() {
		synchronized (lock) {
			return durable;
		}
	}

	/** Waits until everything submitted is on disk; false when that did not happen within {@code timeoutMillis}. */
	boolean flush(long timeoutMillis) throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis);
		synchronized (lock) {
			while (durable < submitted) {
				long remaining = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
				if (remaining <= 0) return false;
				lock.wait(remaining);
			}
			return true;
		}
	}

	/** Flushes, then stops the thread. Anything still unwritten stays in the journal for the next start. */
	@Override
	public void close() {
		try {
			if (!flush(120_000)) {
				LOGGER.error("Dynamic content revision {} was not written before shutdown; the journal keeps it",
						submitted);
			}
		} catch (InterruptedException interrupted) {
			Thread.currentThread().interrupt();
		} finally {
			synchronized (lock) {
				closed = true;
			}
			executor.shutdownNow();
		}
	}

	private void drain() {
		long retryDelay = 250;
		while (true) {
			Snapshot next;
			synchronized (lock) {
				next = pending;
				pending = null;
				if (next == null) {
					draining = false;
					lock.notifyAll();
					return;
				}
			}
			try {
				long started = System.nanoTime();
				write(next);
				try {
					written.accept(next.revision());
				} catch (RuntimeException callbackFailure) {
					LOGGER.warn("Could not finish after writing dynamic content revision {}", next.revision(),
							callbackFailure);
				}
				synchronized (lock) {
					durable = Math.max(durable, next.revision());
					lock.notifyAll();
				}
				LOGGER.debug("Wrote dynamic content revision {} in {} ms", next.revision(),
						TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
				retryDelay = 250;
			} catch (Throwable failure) {
				LOGGER.error("Could not write dynamic content revision {}; retrying", next.revision(), failure);
				synchronized (lock) {
					if (pending == null) pending = next;
					if (closed) {
						draining = false;
						lock.notifyAll();
						return;
					}
				}
				try {
					Thread.sleep(retryDelay);
				} catch (InterruptedException interrupted) {
					synchronized (lock) {
						draining = false;
						lock.notifyAll();
					}
					return;
				}
				retryDelay = Math.min(MAX_RETRY_DELAY_MILLIS, retryDelay * 2);
			}
		}
	}

	private void write(Snapshot snapshot) throws IOException {
		byte[] bytes = encoder.encode(snapshot.revision(), snapshot.definitions());
		Files.createDirectories(dataFile.getParent());
		Path temporary = dataFile.resolveSibling(dataFile.getFileName() + ".tmp");
		try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.CREATE,
				StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
			ByteBuffer buffer = ByteBuffer.wrap(bytes);
			while (buffer.hasRemaining()) channel.write(buffer);
			channel.force(true);
		}
		try {
			Files.move(temporary, dataFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (AtomicMoveNotSupportedException ignored) {
			Files.move(temporary, dataFile, StandardCopyOption.REPLACE_EXISTING);
		}
	}

	private record Snapshot(long revision, List<DynamicContentDefinition> definitions) {
	}
}
