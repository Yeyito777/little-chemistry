package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The journal that carries AI jobs over a server restart. */
final class GenerationJobTest {
	@TempDir
	Path directory;

	private static final GenerationRequest REQUEST = GenerationRequest.recipe(new JsonObject(), null, null);

	@BeforeAll
	static void bootstrapMinecraft() {
		// Opening a workspace exports the API reference, which reads Minecraft classes.
		net.minecraft.SharedConstants.tryDetectVersion();
		net.minecraft.server.Bootstrap.bootStrap();
	}

	private GenerationJob job(Path journal) throws Exception {
		JsonObject request = new JsonObject();
		request.add("context", JsonParser.parseString("{\"recipeType\":\"crafting\"}"));
		JsonObject lock = JsonParser.parseString("{\"tables\":[{\"dimension\":\"minecraft:overworld\",\"pos\":42}]}")
				.getAsJsonObject();
		return GenerationJob.create(journal, "crafting", request, lock,
				List.of(UUID.fromString("00000000-0000-0000-0000-000000000001")));
	}

	@Test
	void aSuspendedJobIsReadBackWithEverythingNeededToCarryItOn() throws Exception {
		Path journal = directory.resolve("generation-jobs");
		GenerationJob job = job(journal);
		job.workspace(directory.resolve("generation-workspace/.jobs/abc"));
		job.checkpoint(new ExocortexAgent.Checkpoint("1790000000000-abcdef", "session-1", 1790000000123L,
				"Invent something.", 2));
		job.addRequester(UUID.fromString("00000000-0000-0000-0000-000000000002"));
		job.addRequester(UUID.fromString("00000000-0000-0000-0000-000000000002"));
		job.suspend();
		assertTrue(job.suspended());
		job.finish();
		assertTrue(Files.isRegularFile(journal.resolve(job.id() + ".json")), "a suspended job keeps its record");

		List<GenerationJob> loaded = GenerationJob.load(journal);
		assertEquals(1, loaded.size());
		GenerationJob back = loaded.get(0);
		assertTrue(back.resumed());
		assertEquals("crafting", back.kind());
		assertEquals("crafting", back.request().getAsJsonObject("context").get("recipeType").getAsString());
		assertEquals(42, back.lock().getAsJsonArray("tables").get(0).getAsJsonObject().get("pos").getAsLong());
		assertEquals(2, back.requesters().size());
		assertEquals(directory.resolve("generation-workspace/.jobs/abc").toAbsolutePath(), back.workspace());
		ExocortexAgent.Checkpoint checkpoint = back.checkpoint();
		assertEquals("1790000000000-abcdef", checkpoint.conversationId());
		assertEquals("session-1", checkpoint.session());
		assertEquals(1790000000123L, checkpoint.startedAt());
		assertEquals("Invent something.", checkpoint.prompt());
		assertEquals(2, checkpoint.turn());

		back.adopt().finish();
		assertFalse(Files.exists(journal.resolve(job.id() + ".json")));
		assertTrue(GenerationJob.load(journal).isEmpty());
	}

	@Test
	void aCopiedWorldNeverCarriesOnTheJobsOfTheWorldItWasCopiedFrom() throws Exception {
		Path live = directory.resolve("live/little-chemistry/generation-jobs");
		GenerationJob job = job(live);
		job.workspace(directory.resolve("live/little-chemistry/generation-workspace/.jobs/abc"));
		job.checkpoint(new ExocortexAgent.Checkpoint("1790000000000-abcdef", "live-session", 5, "p", 1));
		job.suspend();
		assertEquals(1, GenerationJob.load(live).size(), "the world that wrote it resumes it");

		Path copy = directory.resolve("copy/little-chemistry/generation-jobs");
		Files.createDirectories(copy);
		Files.copy(live.resolve(job.id() + ".json"), copy.resolve(job.id() + ".json"));
		assertTrue(GenerationJob.load(copy).isEmpty(), "a copy must not take over the live world's conversation");
		assertTrue(Files.exists(copy.resolve(job.id() + ".json.foreign")));
		assertTrue(GenerationJob.workspacesInUse(copy).isEmpty());

		// A record from before homes were journaled is judged by its workspace.
		JsonObject old = JsonParser.parseString(Files.readString(live.resolve(job.id() + ".json"))).getAsJsonObject();
		old.remove("home");
		Files.writeString(copy.resolve(job.id() + ".json"), old.toString());
		assertTrue(GenerationJob.load(copy).isEmpty());
		Files.writeString(live.resolve(job.id() + ".json"), old.toString());
		assertEquals(1, GenerationJob.load(live).size());
	}

	@Test
	void startingOverForgetsTheConversationAndWorkspaceButKeepsTheRequest() throws Exception {
		Path journal = directory.resolve("generation-jobs");
		GenerationJob job = job(journal);
		job.workspace(directory.resolve("w/.jobs/abc"));
		job.checkpoint(new ExocortexAgent.Checkpoint("1790000000000-abcdef", "s", 5, "p", 1));
		job.startOver();
		GenerationJob back = GenerationJob.load(journal).get(0);
		assertNull(back.checkpoint());
		assertNull(back.workspace());
		assertEquals(2, back.attempts());
		assertEquals("crafting", back.request().getAsJsonObject("context").get("recipeType").getAsString());
	}

	@Test
	void anUnreadableRecordIsSetAsideInsteadOfBlockingTheStart() throws Exception {
		Path journal = directory.resolve("generation-jobs");
		GenerationJob good = job(journal);
		Files.writeString(journal.resolve("broken.json"), "{not json");
		List<GenerationJob> loaded = GenerationJob.load(journal);
		assertEquals(List.of(good.id()), loaded.stream().map(GenerationJob::id).toList());
		assertTrue(Files.exists(journal.resolve("broken.json.bad")));
		good.finish();
	}

	@Test
	void aResumedJobGetsWhatIsLeftOfItsTimeButAtLeastAFewMinutes() throws Exception {
		Path journal = directory.resolve("generation-jobs");
		GenerationJob job = job(journal);
		assertTrue(job.remaining(Duration.ofMinutes(30)).compareTo(Duration.ofMinutes(29)) > 0);
		assertNull(job.remaining(null));
		JsonObject record = JsonParser.parseString(Files.readString(journal.resolve(job.id() + ".json")))
				.getAsJsonObject();
		record.addProperty("elapsedMillis", Duration.ofMinutes(29).toMillis());
		Files.writeString(journal.resolve(job.id() + ".json"), record.toString());
		GenerationJob back = GenerationJob.load(journal).get(0);
		assertEquals(GenerationJob.MIN_REMAINING_AFTER_RESTART, back.remaining(Duration.ofMinutes(30)));
		record.addProperty("elapsedMillis", Duration.ofMinutes(10).toMillis());
		Files.writeString(journal.resolve(job.id() + ".json"), record.toString());
		Duration left = GenerationJob.load(journal).get(0).remaining(Duration.ofMinutes(30));
		assertTrue(left.compareTo(Duration.ofMinutes(19)) > 0 && left.compareTo(Duration.ofMinutes(20)) <= 0, left.toString());
		job.finish();
	}

	@Test
	void onADedicatedServerAKeptWorkspaceKeepsItsLinksForTheTurnStillRunning() throws Exception {
		Path world = directory.resolve("world");
		Files.createDirectories(world.resolve("items"));
		Path root;
		GenerationWorkspace.linksDroppedBeforeWorldOpens = true;
		try {
			try (GenerationWorkspace workspace = GenerationWorkspace.open(world, REQUEST)) {
				root = workspace.root();
				workspace.keep();
			}
			assertTrue(Files.isSymbolicLink(root.resolve("existing")));
		} finally {
			GenerationWorkspace.linksDroppedBeforeWorldOpens = false;
		}
		GenerationWorkspace.unlinkJobsBeforeWorldOpens(world);
		assertFalse(Files.exists(root.resolve("existing"), java.nio.file.LinkOption.NOFOLLOW_LINKS));
	}

	@Test
	void jobLinksAreRemovedBeforeTheWorldIsOpened() throws Exception {
		Path workspace = directory.resolve("generation-workspace");
		Path job = workspace.resolve(".jobs/crashed");
		Files.createDirectories(job.resolve("items"));
		Files.createDirectories(directory.resolve("snapshot"));
		Files.createSymbolicLink(job.resolve("existing"), directory.resolve("snapshot"));
		Files.createSymbolicLink(job.resolve(".existing-sourcepath"), directory.resolve("gone"));
		GenerationWorkspace.unlinkJobsBeforeWorldOpens(workspace);
		assertFalse(Files.exists(job.resolve("existing"), java.nio.file.LinkOption.NOFOLLOW_LINKS));
		assertFalse(Files.exists(job.resolve(".existing-sourcepath"), java.nio.file.LinkOption.NOFOLLOW_LINKS));
		assertTrue(Files.isDirectory(job.resolve("items")));
		assertTrue(Files.isDirectory(directory.resolve("snapshot")), "the link's target is untouched");
	}

	@Test
	void aWorldStartKeepsTheWorkspacesOfJournaledJobsAndDeletesTheRest() throws Exception {
		Path world = directory.resolve("little-chemistry/generation-workspace");
		Path journal = GenerationJob.directoryForWorkspaceRoot(world);
		assertEquals(directory.resolve("little-chemistry/generation-jobs").toAbsolutePath(), journal);
		Path kept = world.resolve(".jobs/kept");
		Path stale = world.resolve(".jobs/stale");
		Files.createDirectories(kept.resolve("items"));
		Files.writeString(kept.resolve("items/Work.java"), "class Work {}");
		Files.createDirectories(stale);
		GenerationJob job = job(journal);
		job.workspace(kept);
		job.suspend();

		Set<Path> inUse = GenerationJob.workspacesInUse(journal);
		GenerationWorkspace.deleteJobsExcept(world.resolve(".jobs"), inUse);
		assertTrue(Files.isRegularFile(kept.resolve("items/Work.java")));
		assertFalse(Files.exists(stale));
	}

	@Test
	void aSuspendedWorkspaceSurvivesClosingAndReopensWithItsWorkAndAFreshSnapshotLink() throws Exception {
		Path world = directory.resolve("world");
		Files.createDirectories(world.resolve("items/ember"));
		Files.writeString(world.resolve("items/ember/definition.json"), "{}");
		Path root;
		try (GenerationWorkspace workspace = GenerationWorkspace.open(world, REQUEST)) {
			root = workspace.root();
			Files.writeString(root.resolve("items/Draft.java"), "class Draft {}");
			workspace.keep();
		}
		assertTrue(Files.isRegularFile(root.resolve("items/Draft.java")), "a kept workspace is not deleted");
		assertFalse(Files.isSymbolicLink(root.resolve("existing")), "Minecraft refuses worlds with symbolic links");
		ExistingSnapshot.reset(world);

		try (GenerationWorkspace reopened = GenerationWorkspace.reopen(world, root)) {
			assertEquals(root, reopened.root());
			assertTrue(Files.isRegularFile(root.resolve("items/Draft.java")));
			assertTrue(Files.isRegularFile(root.resolve("existing/items/ember/definition.json")));
		}
		assertFalse(Files.exists(root), "a reopened workspace is deleted when its job ends");
		assertNull(GenerationWorkspace.reopen(world, root), "a missing workspace cannot be reopened");
		assertNull(GenerationWorkspace.reopen(world, directory.resolve("elsewhere")));
	}
}
