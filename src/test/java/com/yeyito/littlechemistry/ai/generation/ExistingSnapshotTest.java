package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ExistingSnapshotTest {
	@TempDir
	Path temporaryDirectory;

	private static final GenerationRequest REQUEST = GenerationRequest.recipe(new JsonObject(), null, null);

	private Path world() throws Exception {
		Path world = temporaryDirectory.resolve("world");
		write(world.resolve("items/ember_shard/definition.json"), "{\"name\":\"ember_shard\"}");
		write(world.resolve("items/ember_shard/C_ember_shard_Content.java"),
				"package items.c_ember_shard;\npublic final class C_ember_shard_Content {}\n");
		write(world.resolve("items/ember_shard/GeneratedBehaviorImpl.java"), "public final class GeneratedBehaviorImpl {}\n");
		write(world.resolve("helpers/glow/Glow.java"), "package helpers.glow;\npublic final class Glow {}\n");
		write(world.resolve("textures/ember_shard/canonical.json"), "{}");
		return world;
	}

	@Test
	void jobsShareOneReadOnlySnapshotWhileTheWorldIsUnchanged() throws Exception {
		Path world = world();
		try (GenerationWorkspace first = GenerationWorkspace.open(world, REQUEST);
				GenerationWorkspace second = GenerationWorkspace.open(world, REQUEST)) {
			Path existing = first.root().resolve("existing");
			assertTrue(Files.isSymbolicLink(existing));
			assertEquals(existing.toRealPath(), second.root().resolve("existing").toRealPath());
			assertTrue(existing.toRealPath().startsWith(world.resolve(ExistingSnapshot.DIRECTORY)));

			Path definition = existing.resolve("items/ember_shard/definition.json");
			assertEquals("{\"name\":\"ember_shard\"}", Files.readString(definition));
			assertFalse(Files.isWritable(definition));
			// The snapshot owns its files: rewriting the world in place must not reach it.
			assertNotEquals(Files.getAttribute(definition, "unix:ino"),
					Files.getAttribute(world.resolve("items/ember_shard/definition.json"), "unix:ino"));

			// The compiler source path has factories and helpers by package, not behaviors.
			assertTrue(Files.isRegularFile(first.existingRoot().resolve("items/c_ember_shard/C_ember_shard_Content.java")));
			assertTrue(Files.isRegularFile(first.existingRoot().resolve("helpers/glow/Glow.java")));
			assertTrue(Files.isRegularFile(first.root().resolve(".existing-sourcepath/helpers/glow/Glow.java")));
			assertEquals(definition.toRealPath(), first.resolve("existing/items/ember_shard/definition.json").toRealPath());
		}
	}

	@Test
	void aChangedWorldGetsANewSnapshotThatLinksUnchangedFilesAndTheOldOneGoesWhenUnused() throws Exception {
		Path world = world();
		GenerationWorkspace before = GenerationWorkspace.open(world, REQUEST);
		Path oldSnapshot = before.root().resolve("existing").toRealPath();
		Path oldHelper = oldSnapshot.resolve("helpers/glow/Glow.java");

		// A commit replaces a file (temporary file + rename, as the exporter does) and adds another.
		Path definition = world.resolve("items/ember_shard/definition.json");
		Path temporary = definition.resolveSibling("definition.json.tmp-1");
		Files.writeString(temporary, "{\"name\":\"ember_shard\",\"v\":2}");
		Files.move(temporary, definition, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		write(world.resolve("blocks/frost_lamp/definition.json"), "{\"name\":\"frost_lamp\"}");

		try (GenerationWorkspace after = GenerationWorkspace.open(world, REQUEST)) {
			Path newSnapshot = after.root().resolve("existing").toRealPath();
			assertNotEquals(oldSnapshot, newSnapshot);
			assertEquals("{\"name\":\"ember_shard\",\"v\":2}",
					Files.readString(newSnapshot.resolve("items/ember_shard/definition.json")));
			assertTrue(Files.isRegularFile(newSnapshot.resolve("blocks/frost_lamp/definition.json")));
			assertEquals(Files.getAttribute(oldHelper, "unix:ino"),
					Files.getAttribute(newSnapshot.resolve("helpers/glow/Glow.java"), "unix:ino"));
			// The running job keeps its own view.
			assertEquals("{\"name\":\"ember_shard\"}",
					Files.readString(before.root().resolve("existing/items/ember_shard/definition.json")));

			before.close();
			for (int wait = 0; wait < 100 && Files.exists(oldSnapshot); wait++) Thread.sleep(20);
			assertFalse(Files.exists(oldSnapshot));
			assertFalse(Files.exists(before.root()));
		}
		// The newest snapshot stays for the next job.
		try (var snapshots = Files.list(world.resolve(ExistingSnapshot.DIRECTORY))) {
			assertEquals(1, snapshots.count());
		}
	}

	@Test
	void aRepairWorkspaceUsesTheSnapshotAndWorldLoadClearsSnapshots() throws Exception {
		Path world = world();
		Path job = world.resolve(".jobs/original-job");
		var definition = new com.yeyito.littlechemistry.content.DynamicContentDefinition(
				com.yeyito.littlechemistry.content.DynamicContentType.ITEM, "ember_shard", "Ember Shard", 0L,
				"0".repeat(64), null, null, com.yeyito.littlechemistry.content.DynamicItemProperties.DEFAULT, null,
				com.yeyito.littlechemistry.behavior.DynamicBehaviorSource.completeLegacySource(null));
		try (GenerationWorkspace repair = GenerationWorkspace.openRepair(world, job, definition)) {
			assertTrue(Files.isSymbolicLink(job.resolve("existing")));
			assertTrue(Files.isRegularFile(job.resolve("existing/helpers/glow/Glow.java")));
			assertTrue(Files.isRegularFile(job.resolve("items/ember_shard/GeneratedBehaviorImpl.java")));
		}
		assertFalse(Files.exists(job));
		GenerationWorkspace.initialize(world, java.util.List.of());
		assertFalse(Files.exists(world.resolve(ExistingSnapshot.DIRECTORY)));
	}

	private static void write(Path path, String text) throws Exception {
		Files.createDirectories(path.getParent());
		Files.writeString(path, text);
	}
}
