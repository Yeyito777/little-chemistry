package com.yeyito.littlechemistry.client;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorCapability;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentJson;
import com.yeyito.littlechemistry.mixin.CreativeModeTabsAccessor;
import com.yeyito.littlechemistry.network.DynamicAssetRequestPayload;
import com.yeyito.littlechemistry.network.DynamicContentDeflatedPayload;
import com.yeyito.littlechemistry.network.DynamicContentDeltaPayload;
import com.yeyito.littlechemistry.network.DynamicContentPayload;
import com.yeyito.littlechemistry.network.DynamicContentResyncPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.recipebook.RecipeUpdateListener;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Client half of catalog sync. Whole catalogs and deltas are inflated and decoded on one worker thread, in arrival
 * order, against the worker's own copy of the catalog; the render thread only installs the prepared result, and
 * spreads the follow-up refreshes over the next client ticks. A delta that does not follow the worker's revision makes
 * the client ask the server to resync, so a client that missed one recovers without a reconnect.
 */
public final class ClientCatalogSync {
	private static final Logger LOGGER = LoggerFactory.getLogger(ClientCatalogSync.class);
	private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "Little Chemistry catalog sync");
		thread.setDaemon(true);
		return thread;
	});
	private static final long RESYNC_RETRY_NANOS = TimeUnit.SECONDS.toNanos(10);

	/** Bumped on disconnect; work started for an older connection is dropped. */
	private static volatile long connection;

	// Worker-thread state: the catalog as of the last payload decoded, possibly ahead of what the render thread shows.
	private static long workerConnection = -1;
	private static UUID workerServer;
	private static long workerRevision = -1;
	private static List<DynamicContentDefinition> workerDefinitions = List.of();
	private static final Map<String, LiveSource> liveSourceCache = new HashMap<>();
	private static volatile boolean awaitingResync;
	private static volatile long resyncRequestedNanos;

	// Render-thread state.
	private static UUID activeServer;
	private static long activeRevision = -1;
	private static final ArrayDeque<Step> steps = new ArrayDeque<>();

	private ClientCatalogSync() {
	}

	static void initialize() {
		ClientPlayNetworking.registerGlobalReceiver(DynamicContentPayload.TYPE, (payload, context) -> {
			long epoch = connection;
			Minecraft client = context.client();
			WORKER.execute(() -> receiveCatalog(client, epoch, payload.serverId(), payload.revision(),
					payload::definitionsJson));
		});
		ClientPlayNetworking.registerGlobalReceiver(DynamicContentDeflatedPayload.TYPE, (payload, context) -> {
			long epoch = connection;
			Minecraft client = context.client();
			WORKER.execute(() -> receiveCatalog(client, epoch, payload.serverId(), payload.revision(),
					() -> payload.inflate().definitionsJson()));
		});
		ClientPlayNetworking.registerGlobalReceiver(DynamicContentDeltaPayload.TYPE, (payload, context) -> {
			long epoch = connection;
			Minecraft client = context.client();
			WORKER.execute(() -> receiveDelta(client, epoch, payload));
		});
		ClientTickEvents.END_CLIENT_TICK.register(ClientCatalogSync::tick);
		// The epoch moves at once (any thread) so in-flight work for this connection is dropped.
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> connection++);
		ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
			activeServer = null;
			activeRevision = -1;
			steps.clear();
			awaitingResync = false;
		});
	}

	public static UUID activeServer() {
		return activeServer;
	}

	@FunctionalInterface
	private interface CatalogBytes {
		byte[] get() throws IOException;
	}

	private static boolean beginWork(long epoch) {
		if (epoch != connection) return false;
		if (workerConnection != epoch) {
			workerConnection = epoch;
			workerServer = null;
			workerRevision = -1;
			workerDefinitions = List.of();
			liveSourceCache.clear();
			awaitingResync = false;
		}
		return true;
	}

	private static void receiveCatalog(Minecraft client, long epoch, UUID serverId, long revision, CatalogBytes bytes) {
		if (!beginWork(epoch)) return;
		if (serverId.equals(workerServer) && (revision < workerRevision || revision == workerRevision && !awaitingResync)) {
			LOGGER.debug("Ignoring Little Chemistry catalog revision {}; this client already has {}", revision,
					workerRevision);
			return;
		}
		long started = System.nanoTime();
		try {
			byte[] json = bytes.get();
			DynamicContentJson.Decoded decoded = DynamicContentJson.decodeSynchronized(json);
			if (!decoded.serverId().equals(serverId) || decoded.revision() != revision) {
				throw new IOException("The synchronized definitions do not match their packet metadata");
			}
			workerServer = serverId;
			workerRevision = revision;
			workerDefinitions = decoded.definitions();
			awaitingResync = false;
			Prepared prepared = prepare(epoch, serverId, revision, workerDefinitions, "catalog", started);
			client.execute(() -> install(client, prepared));
			writeCache(serverId, json);
		} catch (Exception error) {
			LittleChemistry.LOGGER.error("Could not apply synchronized Little Chemistry content", error);
			client.execute(() -> {
				if (client.player != null && epoch == connection) {
					client.player.sendSystemMessage(Component.literal(
							"[Little Chemistry] Could not install server content: " + safeMessage(error))
							.withStyle(ChatFormatting.RED));
				}
			});
		}
	}

	private static void receiveDelta(Minecraft client, long epoch, DynamicContentDeltaPayload payload) {
		if (!beginWork(epoch)) return;
		if (!payload.serverId().equals(workerServer) || payload.baseRevision() != workerRevision) {
			if (payload.serverId().equals(workerServer) && payload.revision() <= workerRevision) return;
			LOGGER.debug("Little Chemistry delta {} -> {} does not follow this client's revision {}; resyncing",
					payload.baseRevision(), payload.revision(), workerRevision);
			requestResync(client, epoch, false);
			return;
		}
		long started = System.nanoTime();
		List<DynamicContentDefinition> updated;
		try {
			DynamicContentJson.Delta delta = DynamicContentJson.decodeDelta(payload.inflate());
			if (!delta.serverId().equals(payload.serverId()) || delta.baseRevision() != payload.baseRevision()
					|| delta.revision() != payload.revision()) {
				throw new IOException("The synchronized delta does not match its packet metadata");
			}
			updated = delta.applyTo(workerDefinitions);
		} catch (Exception error) {
			// Asking for the same delta again would fail the same way; the whole catalog replaces this client's copy.
			LittleChemistry.LOGGER.error("Could not apply a Little Chemistry content delta; requesting the whole catalog",
					error);
			requestResync(client, epoch, true);
			return;
		}
		workerRevision = payload.revision();
		workerDefinitions = updated;
		awaitingResync = false;
		Prepared prepared = prepare(epoch, payload.serverId(), payload.revision(), updated, "delta", started);
		client.execute(() -> install(client, prepared));
		// The on-disk copy follows too, unless a newer revision was decoded first.
		UUID serverId = payload.serverId();
		long revision = payload.revision();
		WORKER.execute(() -> {
			if (beginWork(epoch) && serverId.equals(workerServer) && workerRevision == revision) {
				writeCache(serverId, DynamicContentJson.encodeCompact(serverId, revision, workerDefinitions));
			}
		});
	}

	/** Asks for the deltas after this client's revision, or for the whole catalog when {@code whole} or it has none. */
	private static void requestResync(Minecraft client, long epoch, boolean whole) {
		long now = System.nanoTime();
		if (awaitingResync && now - resyncRequestedNanos < RESYNC_RETRY_NANOS) return;
		awaitingResync = true;
		resyncRequestedNanos = now;
		UUID server = whole || workerServer == null ? DynamicContentResyncPayload.NONE : workerServer;
		long revision = whole || workerServer == null ? -1 : workerRevision;
		client.execute(() -> {
			if (epoch == connection && ClientPlayNetworking.canSend(DynamicContentResyncPayload.TYPE)) {
				ClientPlayNetworking.send(new DynamicContentResyncPayload(server, revision));
			}
		});
	}

	/** Everything about a revision that can be worked out away from the render thread. */
	private static Prepared prepare(long epoch, UUID serverId, long revision, List<DynamicContentDefinition> definitions,
			String kind, long startedNanos) {
		Map<String, String> liveSources = new HashMap<>();
		Map<String, LiveSource> retained = new HashMap<>();
		for (DynamicContentDefinition definition : definitions) {
			LiveSource cached = liveSourceCache.get(definition.name());
			if (cached == null || !cached.source().equals(definition.behaviorSource())) {
				cached = new LiveSource(definition.behaviorSource(), DynamicBehaviorSource.capabilities(
						definition.behaviorSource()).contains(DynamicBehaviorCapability.LIVE));
			}
			retained.put(definition.name(), cached);
			if (cached.live()) liveSources.put(definition.name(), cached.source());
		}
		liveSourceCache.clear();
		liveSourceCache.putAll(retained);
		LOGGER.debug("Decoded Little Chemistry {} revision {} off the render thread in {} ms", kind, revision,
				TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos));
		return new Prepared(epoch, serverId, revision, definitions, Map.copyOf(liveSources), kind);
	}

	/** Render thread: swaps textures and catalog together, then queues the slower refreshes one per tick. */
	private static void install(Minecraft client, Prepared prepared) {
		if (prepared.connection() != connection) return;
		if (prepared.serverId().equals(activeServer) && prepared.revision() <= activeRevision) return;
		long started = System.nanoTime();
		activeServer = prepared.serverId();
		activeRevision = prepared.revision();
		try {
			RuntimeTextureStore.prepare(client, prepared.serverId(), prepared.definitions())
					.whenComplete((preparation, error) -> client.execute(() -> {
						if (!isCurrent(prepared)) {
							if (preparation != null) preparation.close();
							return;
						}
						if (error != null) {
							LittleChemistry.LOGGER.error("Could not prepare the Little Chemistry asset cache", error);
							return;
						}
						commit(client, prepared, preparation);
					}));
		} catch (Exception error) {
			LittleChemistry.LOGGER.error("Could not prepare the Little Chemistry asset cache", error);
		}
		LOGGER.debug("Started installing Little Chemistry revision {} in {} ms on the render thread",
				prepared.revision(), TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
	}

	private static void commit(Minecraft client, Prepared prepared, RuntimeTextureStore.Preparation preparation) {
		long started = System.nanoTime();
		List<String> missing;
		try {
			missing = RuntimeTextureStore.commit(client, prepared.serverId(), preparation, () -> {
				// An integrated server shares this process's catalog and already holds this revision or a newer one.
				if (!client.hasSingleplayerServer()) DynamicContentCatalog.replace(prepared.definitions());
			});
		} catch (Throwable commitError) {
			LittleChemistry.LOGGER.error("Could not commit the Little Chemistry catalog and textures", commitError);
			return;
		}
		LOGGER.debug("Committed Little Chemistry revision {} textures and catalog in {} ms", prepared.revision(),
				TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
		com.yeyito.littlechemistry.client.ability.AbilityBinds.catalogApplied(prepared.serverId(), prepared.definitions());
		com.yeyito.littlechemistry.client.hud.HudLayouts.catalogApplied(prepared.serverId(), prepared.definitions());
		step(prepared, "live features", () -> {
			com.yeyito.littlechemistry.live.client.LiveClientRuntime.catalogApplied(client, prepared.liveSources());
			if (client.level != null) {
				for (var entity : client.level.entitiesForRendering()) {
					if (entity instanceof com.yeyito.littlechemistry.content.DynamicCarrierEntity dynamic) {
						dynamic.refreshDimensions();
					}
				}
			}
		});
		step(prepared, "fluid meshes", () -> DynamicFluidMeshes.refresh(client));
		// Only invalidated: the creative screen (on open and every tick) and the ingredient list rebuild invalidated
		// tabs and their search index themselves. Rebuilding eagerly cost ~150 ms per commit even for players who never
		// open them.
		CreativeModeTabsAccessor.littleChemistry$setCachedParameters(null);
		step(prepared, "recipe book", () -> {
			refreshRecipeBook(client);
			for (int start = 0; start < missing.size(); start += DynamicAssetRequestPayload.MAX_HASHES) {
				int end = Math.min(missing.size(), start + DynamicAssetRequestPayload.MAX_HASHES);
				ClientPlayNetworking.send(new DynamicAssetRequestPayload(missing.subList(start, end)));
			}
			LittleChemistry.LOGGER.info("Applied Little Chemistry {} revision {} with {} entries; requesting {} assets",
					prepared.kind(), prepared.revision(), prepared.definitions().size(), missing.size());
		});
	}

	private static boolean isCurrent(Prepared prepared) {
		return prepared.connection() == connection && prepared.serverId().equals(activeServer)
				&& prepared.revision() == activeRevision;
	}

	private static void step(Prepared prepared, String name, Runnable work) {
		steps.addLast(new Step(prepared, name, work));
	}

	/** Runs one queued refresh per client tick; refreshes of a revision already superseded are skipped. */
	private static void tick(Minecraft client) {
		while (!steps.isEmpty()) {
			Step step = steps.pollFirst();
			if (!isCurrent(step.prepared())) continue;
			long started = System.nanoTime();
			try {
				step.work().run();
			} catch (Throwable error) {
				LittleChemistry.LOGGER.error("Could not refresh Little Chemistry {} after a catalog change", step.name(), error);
			}
			LOGGER.debug("Refreshed {} for Little Chemistry revision {} in {} ms", step.name(),
					step.prepared().revision(), TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started));
			break;
		}
		if (awaitingResync && System.nanoTime() - resyncRequestedNanos >= RESYNC_RETRY_NANOS) {
			long epoch = connection;
			WORKER.execute(() -> {
				if (beginWork(epoch) && awaitingResync && System.nanoTime() - resyncRequestedNanos >= RESYNC_RETRY_NANOS) {
					requestResync(client, epoch, workerServer == null);
				}
			});
		}
	}

	private static void writeCache(UUID serverId, byte[] json) {
		try {
			Path directory = FabricLoader.getInstance().getConfigDir()
					.resolve("little-chemistry")
					.resolve("cache")
					.resolve(serverId.toString());
			Files.createDirectories(directory);
			Path definitions = directory.resolve("definitions.json");
			Path temporary = definitions.resolveSibling("definitions.json.tmp");
			Files.write(temporary, json);
			Files.move(temporary, definitions, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException error) {
			LittleChemistry.LOGGER.warn("Could not cache the Little Chemistry catalog", error);
		}
	}

	private static void refreshRecipeBook(Minecraft client) {
		if (client.player == null || client.level == null || client.getConnection() == null) return;
		ClientRecipeBook recipeBook = client.player.getRecipeBook();
		recipeBook.rebuildCollections();
		client.getConnection().searchTrees().updateRecipes(recipeBook, client.level);
		if (client.gui.screen() instanceof RecipeUpdateListener listener) listener.recipesUpdated();
	}

	private static String safeMessage(Exception error) {
		String message = error.getMessage();
		if (message == null || message.isBlank()) {
			return error.getClass().getSimpleName();
		}
		return message.replaceAll("[\\r\\n]+", " ");
	}

	private record Prepared(long connection, UUID serverId, long revision, List<DynamicContentDefinition> definitions,
			Map<String, String> liveSources, String kind) {
	}

	private record Step(Prepared prepared, String name, Runnable work) {
	}

	private record LiveSource(String source, boolean live) {
	}
}
