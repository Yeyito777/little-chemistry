package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynamicContentDeltaTest {
	private static final String TEXTURE_HASH = "0".repeat(64);
	private static final UUID SERVER = UUID.fromString("6a4f0c1e-6f7e-4e43-9d55-1b0c8f9e2a10");

	@TempDir
	Path temporaryDirectory;

	@BeforeAll
	static void bootstrapMinecraftRegistries() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void deltaRoundTripsItsChangeAndMetadata() {
		DynamicContentDefinition added = item("brass_whistle");
		byte[] encoded = DynamicContentJson.encodeDelta(SERVER, 4, 5, List.of(added), List.of("old_thing"));

		DynamicContentJson.Delta delta = DynamicContentJson.decodeDelta(encoded);

		assertEquals(SERVER, delta.serverId());
		assertEquals(4, delta.baseRevision());
		assertEquals(5, delta.revision());
		assertEquals(List.of("old_thing"), delta.removals());
		assertEquals(DynamicContentJson.encodeDefinition(added), DynamicContentJson.encodeDefinition(
				delta.upserts().getFirst()));
	}

	@Test
	void appliedDeltasReproduceTheServerCatalogExactly() {
		// The server's own mutations: append, replace in place, delete. Clients only ever see the deltas.
		List<DynamicContentDefinition> server = new ArrayList<>(List.of(item("alpha"), item("beta"), item("gamma")));
		List<DynamicContentDefinition> client = List.copyOf(server);
		long revision = 10;

		DynamicContentDefinition delta = item("delta");
		server.add(delta);
		client = roundTrip(revision++, List.of(delta), List.of()).applyTo(client);

		DynamicContentDefinition repaired = server.get(1).withBehaviorSource(server.get(1).behaviorSource()
				.replace("public final class", "/* repaired */ public final class"));
		server.set(1, repaired);
		client = roundTrip(revision++, List.of(repaired), List.of()).applyTo(client);

		server.removeIf(definition -> definition.name().equals("alpha"));
		client = roundTrip(revision++, List.of(), List.of("alpha")).applyTo(client);

		assertArrayEquals(DynamicContentJson.encodeCompact(SERVER, revision, server),
				DynamicContentJson.encodeCompact(SERVER, revision, client));
		assertEquals(List.of("beta", "gamma", "delta"), client.stream().map(DynamicContentDefinition::name).toList());
		assertTrue(client.get(0).behaviorSource().contains("/* repaired */"));
	}

	@Test
	void deltaThatReplacesAndRemovesTheSameEntryIsRejected() {
		DynamicContentJson.Delta delta = roundTrip(1, List.of(item("alpha")), List.of("alpha"));

		assertThrows(IllegalArgumentException.class, () -> delta.applyTo(List.of(item("alpha"))));
	}

	@Test
	void deltaMustAdvanceTheRevision() {
		byte[] encoded = DynamicContentJson.encodeDelta(SERVER, 5, 5, List.of(), List.of());

		assertThrows(IllegalArgumentException.class, () -> DynamicContentJson.decodeDelta(encoded));
	}

	@Test
	void synchronizedDecodeMatchesPersistedDecodeWithoutRecoveryDigests() {
		byte[] catalog = DynamicContentJson.encodeCompact(SERVER, 3, List.of(item("alpha"), item("beta")));

		DynamicContentJson.Decoded persisted = DynamicContentJson.decode(catalog);
		DynamicContentJson.Decoded synchronizedCatalog = DynamicContentJson.decodeSynchronized(catalog);

		assertEquals(persisted.definitions(), synchronizedCatalog.definitions());
		assertEquals(3, synchronizedCatalog.revision());
		assertTrue(synchronizedCatalog.recoveryDefinitionDigests().isEmpty());
	}

	@Test
	void journalReplayAppliesCommitsPastTheCatalogInOrder() throws Exception {
		DynamicContentJournal journal = new DynamicContentJournal(temporaryDirectory.resolve("journal"));
		List<DynamicContentDefinition> base = List.of(item("alpha"));
		journal.append(5, DynamicContentJson.encodeDelta(SERVER, 4, 5, List.of(item("stale")), List.of()));
		journal.append(6, DynamicContentJson.encodeDelta(SERVER, 5, 6, List.of(item("beta")), List.of()));
		journal.append(7, DynamicContentJson.encodeDelta(SERVER, 6, 7, List.of(item("gamma")), List.of("alpha")));

		DynamicContentManager.Replayed replayed = DynamicContentManager.replayJournal(journal, SERVER, 5, base);

		assertEquals(7, replayed.revision());
		assertEquals(List.of("beta", "gamma"), replayed.definitions().stream().map(DynamicContentDefinition::name).toList());
		journal.deleteThrough(7);
		assertTrue(journal.entries().isEmpty());
	}

	@Test
	void journalReplayStopsAtAGapAndSetsTheRestAside() throws Exception {
		Path directory = temporaryDirectory.resolve("journal");
		DynamicContentJournal journal = new DynamicContentJournal(directory);
		journal.append(6, DynamicContentJson.encodeDelta(SERVER, 5, 6, List.of(item("beta")), List.of()));
		journal.append(8, DynamicContentJson.encodeDelta(SERVER, 7, 8, List.of(item("lost")), List.of()));
		journal.append(9, DynamicContentJson.encodeDelta(SERVER, 8, 9, List.of(item("later")), List.of()));

		DynamicContentManager.Replayed replayed = DynamicContentManager.replayJournal(journal, SERVER, 5,
				List.of(item("alpha")));

		assertEquals(6, replayed.revision());
		assertEquals(List.of("alpha", "beta"), replayed.definitions().stream().map(DynamicContentDefinition::name).toList());
		assertEquals(List.of(6L), journal.entries().stream().map(DynamicContentJournal.Entry::revision).toList());
		try (var siblings = Files.list(temporaryDirectory)) {
			Path setAside = siblings.filter(path -> path.getFileName().toString().startsWith("journal.unreplayed-"))
					.findFirst().orElseThrow();
			try (var kept = Files.list(setAside)) {
				assertEquals(2, kept.count(), "entries after the gap are kept for manual recovery, not applied");
			}
		}
	}

	@Test
	void journalReplayRejectsAnotherWorldsEntries() throws Exception {
		DynamicContentJournal journal = new DynamicContentJournal(temporaryDirectory.resolve("journal"));
		journal.append(6, DynamicContentJson.encodeDelta(UUID.randomUUID(), 5, 6, List.of(item("beta")), List.of()));

		DynamicContentManager.Replayed replayed = DynamicContentManager.replayJournal(journal, SERVER, 5, List.of());

		assertEquals(5, replayed.revision());
		assertFalse(replayed.definitions().stream().anyMatch(definition -> definition.name().equals("beta")));
	}

	private static DynamicContentJson.Delta roundTrip(long base, List<DynamicContentDefinition> upserts,
			List<String> removals) {
		return DynamicContentJson.decodeDelta(DynamicContentJson.encodeDelta(SERVER, base, base + 1, upserts, removals));
	}

	static DynamicContentDefinition item(String name) {
		return new DynamicContentDefinition(
				DynamicContentType.ITEM, name, name, 0L, TEXTURE_HASH, null, null, DynamicItemProperties.DEFAULT, null,
				DynamicBehaviorSource.completeLegacySource(null));
	}
}
