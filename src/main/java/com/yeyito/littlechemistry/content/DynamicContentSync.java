package com.yeyito.littlechemistry.content;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.network.CatalogCompression;
import com.yeyito.littlechemistry.network.DynamicContentDeflatedPayload;
import com.yeyito.littlechemistry.network.DynamicContentDeltaPayload;
import com.yeyito.littlechemistry.network.DynamicContentPayload;
import com.yeyito.littlechemistry.network.DynamicContentResyncPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Server half of catalog sync. A joining player gets the whole catalog once; after that each commit reaches it as a
 * delta from the revision it holds, so a new invention costs players a few kilobytes instead of the whole catalog.
 * A player that is out of step (it asked to resync, or its client predates deltas) gets the whole catalog again,
 * followed by any deltas committed since that snapshot was built. Whole snapshots are encoded off the server thread.
 * Everything here except {@link #catalogBytes()} runs on the server thread.
 */
final class DynamicContentSync {
	private static final Logger LOGGER = LoggerFactory.getLogger(DynamicContentSync.class);
	/** Deltas kept for players that fall behind; past this they get a whole snapshot instead. */
	private static final int HISTORY_ENTRIES = 64;
	private static final long HISTORY_BYTES = 8L * 1024 * 1024;
	/** A client asking for the whole catalog again within this window is ignored (it retries on its own). */
	private static final long RESYNC_COOLDOWN_NANOS = TimeUnit.SECONDS.toNanos(5);

	private final MinecraftServer server;
	private final UUID serverId;
	private final ExecutorService encoder = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "Little Chemistry catalog snapshot");
		thread.setDaemon(true);
		return thread;
	});
	private final ArrayDeque<Delta> history = new ArrayDeque<>();
	private long historyBytes;
	/** Sizes of the changes committed after {@link #snapshot}, for the size projection; never trimmed early. */
	private final ArrayDeque<Growth> growth = new ArrayDeque<>();
	private final Map<UUID, PlayerSync> players = new HashMap<>();
	private long revision;
	private List<DynamicContentDefinition> definitions;
	private Snapshot snapshot;
	private boolean building;
	private volatile long catalogBytes;
	private boolean closed;

	/** Starts from a snapshot built synchronously at load, which also proves the catalog fits the network limits. */
	DynamicContentSync(MinecraftServer server, UUID serverId, long revision, List<DynamicContentDefinition> definitions)
			throws IOException {
		this.server = server;
		this.serverId = serverId;
		this.revision = revision;
		this.definitions = List.copyOf(definitions);
		this.snapshot = Snapshot.build(serverId, revision, this.definitions);
		this.catalogBytes = snapshot.compactBytes();
	}

	/**
	 * Encodes the change from the current revision and checks that the catalog after it still fits the network
	 * limits, before anything is persisted. The projection adds the change to the last exact snapshot size without
	 * subtracting what it replaces, so it can only overestimate.
	 */
	Delta prepare(long revision, List<DynamicContentDefinition> upserts, Collection<String> removals)
			throws IOException {
		byte[] json = DynamicContentJson.encodeDelta(serverId, this.revision, revision, upserts, removals);
		byte[] deflated = CatalogCompression.deflate(json);
		long projectedBytes = projectedBytes() + json.length;
		long projectedDeflated = projectedDeflatedBytes() + deflated.length;
		if (projectedBytes > DynamicContentDeflatedPayload.MAX_INFLATED_BYTES
				|| projectedDeflated > DynamicContentDeflatedPayload.MAX_DEFLATED_BYTES) {
			throw new IOException("Dynamic content catalog exceeds the network safety limit");
		}
		return new Delta(json, new DynamicContentDeltaPayload(serverId, this.revision, revision, deflated));
	}

	/** Sends a committed change to every player in step with it and schedules a fresh whole snapshot for joins. */
	void published(Delta delta, List<DynamicContentDefinition> updatedDefinitions) {
		if (delta.payload().baseRevision() != revision) {
			throw new IllegalStateException("Dynamic content delta does not follow revision " + revision);
		}
		revision = delta.payload().revision();
		definitions = List.copyOf(updatedDefinitions);
		growth.addLast(new Growth(revision, delta.json().length, delta.payload().deflated().length));
		history.addLast(delta);
		historyBytes += delta.payload().deflated().length;
		while (history.size() > HISTORY_ENTRIES || historyBytes > HISTORY_BYTES && history.size() > 1) {
			historyBytes -= history.removeFirst().payload().deflated().length;
		}
		catalogBytes = projectedBytes();
		int sent = 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			PlayerSync sync = players.get(player.getUUID());
			if (sync == null || sync.awaitingSnapshot) continue;
			if (sync.revision == delta.payload().baseRevision()
					&& ServerPlayNetworking.canSend(player, DynamicContentDeltaPayload.TYPE)) {
				ServerPlayNetworking.send(player, delta.payload());
				sync.revision = revision;
				sent++;
			} else {
				sync.awaitingSnapshot = true;
			}
		}
		LOGGER.debug("Sent dynamic content revision {} as a {}-byte delta to {} players", revision,
				delta.payload().deflated().length, sent);
		rebuildSnapshot();
		serveWaiting();
	}

	/** A joining player gets the whole catalog: now when the snapshot is current, otherwise once it is rebuilt. */
	void join(ServerPlayer player) {
		PlayerSync sync = new PlayerSync();
		sync.awaitingSnapshot = true;
		players.put(player.getUUID(), sync);
		// Served directly: the join event fires before the player list includes this player.
		serve(player, sync);
	}

	void leave(UUID player) {
		players.remove(player);
	}

	/** Brings a client that could not apply a delta back in step: missing deltas if still kept, else a snapshot. */
	void resync(ServerPlayer player, DynamicContentResyncPayload request) {
		PlayerSync sync = players.get(player.getUUID());
		if (sync == null || sync.awaitingSnapshot) return;
		if (serverId.equals(request.serverId()) && request.revision() == revision) {
			sync.revision = revision;
			return;
		}
		if (serverId.equals(request.serverId()) && sendDeltas(player, request.revision())) {
			sync.revision = revision;
			LOGGER.debug("Resynchronized {} from revision {} with deltas", player.getGameProfile().name(),
					request.revision());
			return;
		}
		if (sync.sentSnapshot && System.nanoTime() - sync.lastSnapshotNanos < RESYNC_COOLDOWN_NANOS) return;
		sync.awaitingSnapshot = true;
		serveWaiting();
	}

	/** Upper estimate of the compact catalog size; read by verification on generation threads. */
	long catalogBytes() {
		return catalogBytes;
	}

	void close() {
		closed = true;
		encoder.shutdownNow();
		players.clear();
	}

	private long projectedBytes() {
		long total = snapshot.compactBytes();
		for (Growth change : growth) total += change.bytes();
		return total;
	}

	private long projectedDeflatedBytes() {
		long total = snapshot.deflated().deflated().length;
		for (Growth change : growth) total += change.deflatedBytes();
		return total;
	}

	/** Re-encodes the whole catalog off the server thread; while one build runs, newer commits wait for the next. */
	private void rebuildSnapshot() {
		if (building || closed || snapshot.revision() == revision) return;
		building = true;
		long buildRevision = revision;
		List<DynamicContentDefinition> buildDefinitions = definitions;
		CompletableFuture.supplyAsync(() -> {
			try {
				return Snapshot.build(serverId, buildRevision, buildDefinitions);
			} catch (IOException error) {
				throw new java.util.concurrent.CompletionException(error);
			}
		}, encoder).whenComplete((built, error) -> server.execute(() -> {
			building = false;
			if (closed) return;
			if (error != null) {
				LOGGER.error("Could not encode dynamic content snapshot {}", buildRevision, error);
			} else if (built.revision() > snapshot.revision()) {
				snapshot = built;
				while (!growth.isEmpty() && growth.peekFirst().revision() <= built.revision()) growth.removeFirst();
				catalogBytes = projectedBytes();
			}
			if (snapshot.revision() != revision && error == null) rebuildSnapshot();
			serveWaiting();
		}));
	}

	/**
	 * Sends the snapshot to every player waiting for one. A delta-capable player can take a slightly old snapshot plus
	 * the deltas after it; any other waits until the snapshot is current.
	 */
	private void serveWaiting() {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			PlayerSync sync = players.get(player.getUUID());
			if (sync != null && sync.awaitingSnapshot) serve(player, sync);
		}
	}

	private void serve(ServerPlayer player, PlayerSync sync) {
		boolean deltas = ServerPlayNetworking.canSend(player, DynamicContentDeltaPayload.TYPE);
		if (snapshot.revision() != revision && (!deltas || !coveredByHistory(snapshot.revision()))) {
			rebuildSnapshot();
			return;
		}
		sync.awaitingSnapshot = false;
		if (!sendSnapshot(player)) {
			sync.revision = -1;
			return;
		}
		sync.sentSnapshot = true;
		sync.lastSnapshotNanos = System.nanoTime();
		sync.revision = snapshot.revision();
		if (snapshot.revision() != revision) {
			sendDeltas(player, snapshot.revision());
			sync.revision = revision;
		}
	}

	private boolean coveredByHistory(long fromRevision) {
		return fromRevision == revision
				|| !history.isEmpty() && history.peekFirst().payload().baseRevision() <= fromRevision
				&& fromRevision < revision;
	}

	/** Sends every kept delta after {@code fromRevision}; false (sending nothing) when they are not all kept. */
	private boolean sendDeltas(ServerPlayer player, long fromRevision) {
		if (!coveredByHistory(fromRevision) || !ServerPlayNetworking.canSend(player, DynamicContentDeltaPayload.TYPE)) {
			return false;
		}
		for (Delta delta : history) {
			if (delta.payload().baseRevision() >= fromRevision) ServerPlayNetworking.send(player, delta.payload());
		}
		return true;
	}

	private boolean sendSnapshot(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, DynamicContentDeflatedPayload.TYPE)) {
			ServerPlayNetworking.send(player, snapshot.deflated());
			return true;
		}
		if (ServerPlayNetworking.canSend(player, DynamicContentPayload.TYPE)) {
			if (snapshot.plain() != null) {
				ServerPlayNetworking.send(player, snapshot.plain());
				return true;
			}
			LittleChemistry.LOGGER.warn("Player {} runs an older Little Chemistry client that cannot receive this world's "
					+ "{}-byte catalog; it needs the current mod version", player.getGameProfile().name(),
					snapshot.compactBytes());
			return false;
		}
		LittleChemistry.LOGGER.warn("Player {} cannot receive Little Chemistry dynamic content; is the client mod installed?",
				player.getGameProfile().name());
		return false;
	}

	record Delta(byte[] json, DynamicContentDeltaPayload payload) {
	}

	/** The whole catalog at one revision, deflated; the plain form is kept only while old clients could take it. */
	private record Snapshot(long revision, int compactBytes, DynamicContentDeflatedPayload deflated,
			DynamicContentPayload plain) {
		static Snapshot build(UUID serverId, long revision, List<DynamicContentDefinition> definitions)
				throws IOException {
			long started = System.nanoTime();
			byte[] json = DynamicContentJson.encodeCompact(serverId, revision, definitions);
			if (json.length > DynamicContentDeflatedPayload.MAX_INFLATED_BYTES) {
				throw new IOException("Dynamic content catalog exceeds the network safety limit");
			}
			DynamicContentPayload plain = new DynamicContentPayload(serverId, revision, json);
			DynamicContentDeflatedPayload deflated = DynamicContentDeflatedPayload.of(plain);
			if (deflated.deflated().length > DynamicContentDeflatedPayload.MAX_DEFLATED_BYTES) {
				throw new IOException("Dynamic content catalog exceeds the network safety limit");
			}
			LOGGER.debug("Encoded dynamic content snapshot {} ({} bytes, {} deflated) in {} ms", revision, json.length,
					deflated.deflated().length, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
			return new Snapshot(revision, json.length, deflated,
					json.length <= DynamicContentPayload.MAX_DEFINITIONS_BYTES ? plain : null);
		}
	}

	private static final class PlayerSync {
		/** The revision this player's client holds once everything sent so far arrives; -1 when none. */
		long revision = -1;
		boolean awaitingSnapshot;
		boolean sentSnapshot;
		long lastSnapshotNanos;
	}

	private record Growth(long revision, int bytes, int deflatedBytes) {
	}
}
