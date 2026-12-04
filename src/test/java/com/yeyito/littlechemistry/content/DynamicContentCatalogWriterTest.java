package com.yeyito.littlechemistry.content;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Timeout(30)
class DynamicContentCatalogWriterTest {
	private static final UUID SERVER = UUID.fromString("0f1e2d3c-4b5a-4968-8776-a5b4c3d2e1f0");

	@TempDir
	Path temporaryDirectory;

	@BeforeAll
	static void bootstrapMinecraftRegistries() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void writesLandInOrderAndTheNewestRevisionWins() throws Exception {
		Path dataFile = temporaryDirectory.resolve("dynamic-content.json");
		List<Long> written = new CopyOnWriteArrayList<>();
		try (DynamicContentCatalogWriter writer = new DynamicContentCatalogWriter(dataFile, DynamicContentCatalogWriterTest::encode,
				written::add)) {
			for (long revision = 1; revision <= 40; revision++) {
				writer.submit(revision, catalog(revision));
			}
			assertTrue(writer.flush(10_000));
			assertEquals(40, writer.durableRevision());
		}
		DynamicContentJson.Decoded decoded = DynamicContentJson.decode(Files.readAllBytes(dataFile));
		assertEquals(40, decoded.revision());
		assertEquals(40, decoded.definitions().size());
		for (int index = 1; index < written.size(); index++) {
			assertTrue(written.get(index) > written.get(index - 1), "revisions reach disk in commit order");
		}
		assertEquals(40L, written.getLast());
	}

	@Test
	void revisionsMustBeSubmittedInOrder() {
		try (DynamicContentCatalogWriter writer = new DynamicContentCatalogWriter(
				temporaryDirectory.resolve("dynamic-content.json"), DynamicContentCatalogWriterTest::encode, revision -> {
				})) {
			writer.submit(5, catalog(1));
			assertThrows(IllegalArgumentException.class, () -> writer.submit(5, catalog(1)));
			assertThrows(IllegalArgumentException.class, () -> writer.submit(4, catalog(1)));
		}
	}

	@Test
	void theOldCatalogStaysWholeWhileANewOneIsBeingWritten() throws Exception {
		Path dataFile = temporaryDirectory.resolve("dynamic-content.json");
		CountDownLatch encoding = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		try (DynamicContentCatalogWriter writer = new DynamicContentCatalogWriter(dataFile, (revision, definitions) -> {
			if (revision == 2) {
				encoding.countDown();
				await(release);
			}
			return encode(revision, definitions);
		}, revision -> {
		})) {
			writer.submit(1, catalog(1));
			assertTrue(writer.flush(10_000));
			writer.submit(2, catalog(2));
			assertTrue(encoding.await(10, TimeUnit.SECONDS));

			assertEquals(1, DynamicContentJson.decode(Files.readAllBytes(dataFile)).revision());
			assertFalse(writer.flush(50), "flush reports a write still in progress");

			release.countDown();
			assertTrue(writer.flush(10_000));
		}
		assertEquals(2, DynamicContentJson.decode(Files.readAllBytes(dataFile)).revision());
		assertFalse(Files.exists(dataFile.resolveSibling("dynamic-content.json.tmp")));
	}

	@Test
	void aFailedWriteIsRetriedUntilItLands() throws Exception {
		Path dataFile = temporaryDirectory.resolve("dynamic-content.json");
		AtomicInteger attempts = new AtomicInteger();
		List<Long> written = new CopyOnWriteArrayList<>();
		try (DynamicContentCatalogWriter writer = new DynamicContentCatalogWriter(dataFile, (revision, definitions) -> {
			if (attempts.incrementAndGet() <= 2) throw new IllegalStateException("disk full");
			return encode(revision, definitions);
		}, written::add)) {
			writer.submit(3, catalog(3));
			assertTrue(writer.flush(10_000));
		}
		assertEquals(3, attempts.get());
		assertEquals(List.of(3L), written);
		assertEquals(3, DynamicContentJson.decode(Files.readAllBytes(dataFile)).revision());
	}

	@Test
	void closeFlushesEverythingSubmitted() throws Exception {
		Path dataFile = temporaryDirectory.resolve("dynamic-content.json");
		DynamicContentCatalogWriter writer = new DynamicContentCatalogWriter(dataFile, (revision, definitions) -> {
			try {
				Thread.sleep(20);
			} catch (InterruptedException interrupted) {
				throw new IllegalStateException(interrupted);
			}
			return encode(revision, definitions);
		}, revision -> {
		});
		for (long revision = 1; revision <= 5; revision++) writer.submit(revision, catalog(revision));
		writer.close();

		assertEquals(5, DynamicContentJson.decode(Files.readAllBytes(dataFile)).revision());
		assertThrows(IllegalStateException.class, () -> writer.submit(6, catalog(6)));
	}

	@Test
	void durableWritesRetireTheJournalUpToTheirRevision() throws Exception {
		Path dataFile = temporaryDirectory.resolve("dynamic-content.json");
		DynamicContentJournal journal = new DynamicContentJournal(temporaryDirectory.resolve("dynamic-content.journal"));
		for (long revision = 1; revision <= 3; revision++) {
			journal.append(revision, DynamicContentJson.encodeDelta(SERVER, revision - 1, revision,
					List.of(DynamicContentDeltaTest.item("entry_" + revision)), List.of()));
		}
		try (DynamicContentCatalogWriter writer = new DynamicContentCatalogWriter(dataFile,
				DynamicContentCatalogWriterTest::encode, journal::deleteThrough)) {
			writer.submit(2, catalog(2));
			assertTrue(writer.flush(10_000));
			assertEquals(List.of(3L), journal.entries().stream().map(DynamicContentJournal.Entry::revision).toList());
			writer.submit(3, catalog(3));
		}
		assertTrue(journal.entries().isEmpty());
		journal.tidy();
		assertFalse(Files.exists(journal.directory()));
	}

	private static byte[] encode(long revision, List<DynamicContentDefinition> definitions) {
		return DynamicContentJson.encode(SERVER, revision, definitions);
	}

	private static List<DynamicContentDefinition> catalog(long size) {
		return java.util.stream.LongStream.rangeClosed(1, size)
				.mapToObj(index -> DynamicContentDeltaTest.item("entry_" + index))
				.toList();
	}

	private static void await(CountDownLatch latch) {
		try {
			latch.await(10, TimeUnit.SECONDS);
		} catch (InterruptedException interrupted) {
			throw new IllegalStateException(interrupted);
		}
	}
}
