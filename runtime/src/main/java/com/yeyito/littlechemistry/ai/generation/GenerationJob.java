package com.yeyito.littlechemistry.ai.generation;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.ai.exocortex.ExocortexAgent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One in-flight AI job (a recipe, a wand or command creation, a repair), journaled in its world under
 * {@code little-chemistry/generation-jobs/<id>.json} from the moment it starts until it is committed or given up. A
 * stopping server suspends its jobs instead of aborting them (the Exocortex conversations keep running in the daemon);
 * the next start reads the journal and carries every job on: the same conversation, app session, prompt in flight and
 * workspace, or the same request from scratch when the conversation is gone. Like Exocortex's own restarts
 * (docs/app-api.md, "Sessions, reconnecting and restarts").
 *
 * <p>The record holds: {@code kind} (whose manager resumes it), {@code request} (what to generate, kind-specific),
 * {@code lock} (what it holds locked: table, portable table, furnace, workstation positions, signature),
 * {@code requesters}, {@code workspace} (the job directory), {@code conversation} (id, session, startedAt, prompt,
 * turn), {@code elapsedMillis} (running time in earlier processes) and {@code attempts} (fresh starts).
 */
public final class GenerationJob {
	public static final String DIRECTORY = "generation-jobs";
	/** Fresh starts after a lost conversation before the job is given up. */
	static final int MAX_ATTEMPTS = 3;
	/** The least time a job carried over a restart gets, whatever it had used before. */
	static final Duration MIN_REMAINING_AFTER_RESTART = Duration.ofMinutes(5);
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/jobs");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final int FORMAT = 1;
	private static final Set<GenerationJob> LIVE = ConcurrentHashMap.newKeySet();

	private final Path file;
	private final String id;
	private final String kind;
	private final JsonObject record;
	private final boolean resumed;
	private final long runningSince = System.nanoTime();
	private volatile ExocortexAgent agent;
	private volatile boolean suspended;
	private volatile boolean finished;

	private GenerationJob(Path file, String id, String kind, JsonObject record, boolean resumed) {
		this.file = file;
		this.id = id;
		this.kind = kind;
		this.record = record;
		this.resumed = resumed;
	}

	/** The journal directory of a server's world. */
	public static Path directory(MinecraftServer server) {
		return RuntimeStorage.worldRoot(server).resolve(DIRECTORY);
	}

	/** The journal directory beside a world's generation workspace root ({@code little-chemistry/generation-workspace}). */
	static Path directoryForWorkspaceRoot(Path generationWorkspaceRoot) {
		return generationWorkspaceRoot.toAbsolutePath().normalize().getParent().resolve(DIRECTORY);
	}

	/** Journals a new job before its work starts. */
	public static GenerationJob create(Path directory, String kind, JsonObject request, JsonObject lock,
			Collection<UUID> requesters) throws IOException {
		String id = UUID.randomUUID().toString();
		JsonObject record = new JsonObject();
		record.addProperty("format", FORMAT);
		record.addProperty("id", id);
		record.addProperty("kind", kind);
		record.addProperty("home", directory.toAbsolutePath().normalize().toString());
		record.addProperty("created", System.currentTimeMillis());
		record.add("request", request == null ? new JsonObject() : request.deepCopy());
		record.add("lock", lock == null ? new JsonObject() : lock.deepCopy());
		JsonArray people = new JsonArray();
		for (UUID requester : new LinkedHashSet<>(requesters)) people.add(requester.toString());
		record.add("requesters", people);
		record.addProperty("elapsedMillis", 0L);
		record.addProperty("attempts", 1);
		GenerationJob job = new GenerationJob(directory.resolve(id + ".json"), id, kind, record, false);
		job.save();
		LIVE.add(job);
		return job;
	}

	/**
	 * The jobs a previous server process left in this journal, oldest first. A record that cannot be read is set aside
	 * ({@code .bad}) so it never blocks a start.
	 */
	public static List<GenerationJob> load(Path directory) {
		List<GenerationJob> jobs = new ArrayList<>();
		if (!Files.isDirectory(directory)) return jobs;
		List<Path> files;
		try (var paths = Files.list(directory)) {
			files = paths.filter(path -> path.getFileName().toString().endsWith(".json")).sorted().toList();
		} catch (IOException unreadable) {
			LOGGER.error("Could not list the generation job journal {}", directory, unreadable);
			return jobs;
		}
		for (Path file : files) {
			try {
				JsonObject record = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8))
						.getAsJsonObject();
				String id = record.get("id").getAsString();
				String kind = record.get("kind").getAsString();
				if (!file.getFileName().toString().equals(id + ".json")) throw new IOException("id does not match file");
				String home = foreignHome(directory, record);
				if (home != null) {
					// A copied or moved world: the job, its conversation and its session belong to the world that
					// wrote it (which may still be running). Carrying it on here would take over that world's turn.
					LOGGER.warn("Not resuming generation job {}: it was journaled by the world at {}, not this one",
							id, home);
					Files.move(file, file.resolveSibling(file.getFileName() + ".foreign"),
							StandardCopyOption.REPLACE_EXISTING);
					continue;
				}
				jobs.add(new GenerationJob(file, id, kind, record, true));
			} catch (IOException | RuntimeException malformed) {
				LOGGER.error("Setting aside unreadable generation job record {}: {}", file, malformed.toString());
				try {
					Files.move(file, file.resolveSibling(file.getFileName() + ".bad"),
							StandardCopyOption.REPLACE_EXISTING);
				} catch (IOException ignored) {
					// Read-only journal: it is skipped again next start.
				}
			}
		}
		jobs.sort(java.util.Comparator.comparingLong(job -> job.longValue("created")));
		return jobs;
	}

	/**
	 * Where a record was journaled if that is not {@code directory} (the world was copied or moved), else null. Judged
	 * by the record's home, or by its workspace when it has no home.
	 */
	static String foreignHome(Path directory, JsonObject record) {
		Path here = directory.toAbsolutePath().normalize();
		String home = string(record, "home");
		if (home != null) return java.nio.file.Paths.get(home).normalize().equals(here) ? null : home;
		String workspace = string(record, "workspace");
		if (workspace == null) return null;
		Path jobs = here.getParent().resolve("generation-workspace").resolve(".jobs");
		Path parent = java.nio.file.Paths.get(workspace).normalize().getParent();
		return jobs.equals(parent) ? null : workspace;
	}

	/** Job directories journaled jobs still use, which a world start must not delete. */
	static Set<Path> workspacesInUse(Path directory) {
		Set<Path> kept = new java.util.HashSet<>();
		for (GenerationJob job : load(directory)) {
			Path workspace = job.workspace();
			if (workspace != null) kept.add(workspace.toAbsolutePath().normalize());
		}
		return kept;
	}

	/** Takes a job loaded from the journal into this process (counted, suspendable). */
	public GenerationJob adopt() {
		LIVE.add(this);
		return this;
	}

	public String id() {
		return id;
	}

	public String kind() {
		return kind;
	}

	/** True for a job this process loaded from the journal (it ran in an earlier server process). */
	public boolean resumed() {
		return resumed;
	}

	public synchronized JsonObject request() {
		return record.getAsJsonObject("request").deepCopy();
	}

	public synchronized JsonObject lock() {
		return record.getAsJsonObject("lock").deepCopy();
	}

	public synchronized void lock(JsonObject lock) {
		record.add("lock", lock.deepCopy());
		saveQuietly();
	}

	public synchronized Set<UUID> requesters() {
		Set<UUID> requesters = new LinkedHashSet<>();
		if (record.get("requesters") instanceof JsonArray people) {
			for (JsonElement person : people) {
				try {
					requesters.add(UUID.fromString(person.getAsString()));
				} catch (RuntimeException ignored) {
					// A malformed entry only loses one notice.
				}
			}
		}
		return requesters;
	}

	public synchronized void addRequester(UUID requester) {
		JsonArray people = record.getAsJsonArray("requesters");
		for (JsonElement person : people) if (person.getAsString().equals(requester.toString())) return;
		people.add(requester.toString());
		saveQuietly();
	}

	/** Where the conversation stood when last journaled; null before one was created. */
	public synchronized ExocortexAgent.Checkpoint checkpoint() {
		if (!(record.get("conversation") instanceof JsonObject conversation)) return null;
		return new ExocortexAgent.Checkpoint(string(conversation, "id"), string(conversation, "session"),
				conversation.has("startedAt") ? conversation.get("startedAt").getAsLong() : 0,
				string(conversation, "prompt"),
				conversation.has("turn") ? conversation.get("turn").getAsInt() : 1);
	}

	void checkpoint(ExocortexAgent.Checkpoint checkpoint) {
		synchronized (this) {
			JsonObject conversation = new JsonObject();
			conversation.addProperty("id", checkpoint.conversationId());
			if (checkpoint.session() != null) conversation.addProperty("session", checkpoint.session());
			conversation.addProperty("startedAt", checkpoint.startedAt());
			conversation.addProperty("prompt", checkpoint.prompt());
			conversation.addProperty("turn", checkpoint.turn());
			record.add("conversation", conversation);
			record.addProperty("elapsedMillis", elapsedMillis());
			saveQuietly();
		}
	}

	public synchronized Path workspace() {
		String path = string(record, "workspace");
		return path == null ? null : Path.of(path);
	}

	synchronized void workspace(Path root) {
		record.addProperty("workspace", root.toAbsolutePath().normalize().toString());
		saveQuietly();
	}

	public synchronized int attempts() {
		return record.has("attempts") ? record.get("attempts").getAsInt() : 1;
	}

	/** Forgets the lost conversation and workspace: the job starts over on the same request. */
	synchronized void startOver() {
		record.remove("conversation");
		record.remove("workspace");
		record.addProperty("attempts", attempts() + 1);
		saveQuietly();
	}

	/** Running time across processes (time the server was down does not count). */
	synchronized long elapsedMillis() {
		long before = record.has("elapsedMillis") ? record.get("elapsedMillis").getAsLong() : 0;
		return before + (System.nanoTime() - runningSince) / 1_000_000L;
	}

	/** What is left of {@code limit} for this job; a job carried over a restart gets at least a few minutes. */
	Duration remaining(Duration limit) {
		if (limit == null) return null;
		Duration left = limit.minusMillis(elapsedMillis());
		if (resumed && left.compareTo(MIN_REMAINING_AFTER_RESTART) < 0) return MIN_REMAINING_AFTER_RESTART;
		return left.isNegative() ? Duration.ofSeconds(1) : left;
	}

	/** The agent now running this job's conversation; one suspended already is suspended at once. */
	void attach(ExocortexAgent running) {
		agent = running;
		if (suspended) running.suspend();
	}

	public boolean suspended() {
		return suspended;
	}

	/**
	 * The server is stopping: journal the running time and let go of the conversation without aborting it, so the next
	 * start carries the job on. The record stays.
	 */
	public void suspend() {
		synchronized (this) {
			if (finished) return;
			suspended = true;
			record.addProperty("elapsedMillis", elapsedMillis());
			saveQuietly();
		}
		ExocortexAgent running = agent;
		if (running != null) running.suspend();
		LIVE.remove(this);
	}

	/** The job is over (committed, failed for good, or cancelled): its record is deleted. */
	public void finish() {
		synchronized (this) {
			if (finished || suspended) return;
			finished = true;
			try {
				Files.deleteIfExists(file);
			} catch (IOException error) {
				LOGGER.warn("Could not delete finished generation job record {}", file, error);
			}
		}
		LIVE.remove(this);
	}

	public boolean isFinished() {
		return finished;
	}

	/** Suspends every running job (server stopping). */
	public static void suspendAll() {
		for (GenerationJob job : List.copyOf(LIVE)) job.suspend();
	}

	/** Jobs of this process that are neither finished nor suspended. */
	static int liveCount() {
		return LIVE.size();
	}

	private synchronized void save() throws IOException {
		Files.createDirectories(file.getParent());
		Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(temporary, GSON.toJson(record), StandardCharsets.UTF_8);
		Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}

	private void saveQuietly() {
		if (finished) return;
		try {
			save();
		} catch (IOException error) {
			LOGGER.warn("Could not journal generation job {}: {}", id, error.toString());
		}
	}

	private synchronized long longValue(String key) {
		return record.has(key) ? record.get(key).getAsLong() : 0;
	}

	private static String string(JsonObject object, String key) {
		JsonElement value = object.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
	}

	@Override
	public String toString() {
		return kind + " job " + id;
	}
}
