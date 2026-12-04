package com.yeyito.littlechemistry.viewer;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.crafting.AiCraftingManager;
import com.yeyito.littlechemistry.crafting.AiRecipeViewerExport;
import com.yeyito.littlechemistry.network.RecipeViewerPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Keeps clients' recipe viewers current: builds one snapshot of vanilla and invented recipes, sends it
 * on join, and rebroadcasts it after any invented recipe or generated content changes.
 */
public final class RecipeViewerServer {
	private static volatile boolean dirty = true;
	private static MinecraftServer server;
	private static ViewerSnapshot vanilla;
	private static List<DynamicContentDefinition> lastCatalog;
	private static long revision;
	private static RecipeViewerPayload current;
	/** Encoding a snapshot (stack palette plus deflate) took ~30 ms of every commit's tick, so it runs here instead. */
	private static final java.util.concurrent.ExecutorService ENCODER =
			java.util.concurrent.Executors.newSingleThreadExecutor(runnable -> {
				Thread thread = new Thread(runnable, "Little Chemistry recipe viewer snapshot");
				thread.setDaemon(true);
				return thread;
			});
	private static boolean encoding;
	/** Recent snapshots by revision: a join rebuild reaches only the joining player, so others may hold an older one. */
	private static final Map<Long, Sent> SENT = new LinkedHashMap<>() {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, Sent> eldest) {
			return size() > 8;
		}
	};

	private RecipeViewerServer() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().registerLarge(RecipeViewerPayload.TYPE, RecipeViewerPayload.CODEC,
				RecipeViewerPayload.MAX_SNAPSHOT_BYTES + 1024);
		PayloadTypeRegistry.serverboundPlay().register(com.yeyito.littlechemistry.network.RecipeViewerGivePayload.TYPE,
				com.yeyito.littlechemistry.network.RecipeViewerGivePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(com.yeyito.littlechemistry.network.RecipeViewerGivePayload.TYPE,
				(payload, context) -> RecipeViewerCheats.give(context.player(), payload.stack()));
		PayloadTypeRegistry.serverboundPlay().register(com.yeyito.littlechemistry.network.RecipeTransferPayload.TYPE,
				com.yeyito.littlechemistry.network.RecipeTransferPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(com.yeyito.littlechemistry.network.RecipeTransferPayload.TYPE,
				(payload, context) -> RecipeTransferServer.transfer(context.player(), payload));
		ServerLifecycleEvents.SERVER_STARTED.register(started -> {
			server = started;
			vanilla = null;
			current = null;
			encoding = false;
			revision = System.currentTimeMillis();
			markDirty();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			if (server != stopped) return;
			server = null;
			vanilla = null;
			current = null;
			synchronized (SENT) {
				SENT.clear();
			}
			lastCatalog = null;
		});
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((reloaded, resources, success) -> {
			vanilla = null;
			markDirty();
		});
		ServerTickEvents.END_SERVER_TICK.register(ticking -> {
			if (ticking != server) return;
			List<DynamicContentDefinition> catalog = DynamicContentCatalog.definitions();
			if (catalog != lastCatalog) {
				// Single-player shares the catalog with the client, which re-applies equal copies on sync.
				if (lastCatalog == null || !catalog.equals(lastCatalog)) dirty = true;
				lastCatalog = catalog;
			}
			if (!dirty || encoding) return;
			rebuildInBackground(ticking);
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, joined) -> {
			if (joined != server) return;
			// A pending change reaches this player with the next background rebuild; only a first snapshot blocks.
			if (current == null) rebuild();
			send(handler.getPlayer());
		});
	}

	/** Called whenever invented recipes are persisted; the snapshot is rebuilt at the end of the tick. */
	public static void markDirty() {
		dirty = true;
	}

	/** Synchronous rebuild for a join with no snapshot yet; later changes go through {@link #rebuildInBackground}. */
	private static boolean rebuild() {
		MinecraftServer active = server;
		if (active == null) return false;
		dirty = false;
		try {
			ViewerSnapshot snapshot = buildSnapshot(active);
			return install(snapshot, ViewerSnapshotCodec.encode(snapshot, active.registryAccess()));
		} catch (RuntimeException error) {
			LittleChemistry.LOGGER.error("Could not build the recipe viewer snapshot", error);
			return false;
		}
	}

	/**
	 * Collects the snapshot on the server thread (it reads live recipe state) and encodes it off-thread, then installs
	 * and broadcasts it on the server thread. Changes made meanwhile leave {@code dirty} set for the next tick.
	 */
	private static void rebuildInBackground(MinecraftServer active) {
		dirty = false;
		ViewerSnapshot snapshot;
		try {
			snapshot = buildSnapshot(active);
		} catch (RuntimeException error) {
			LittleChemistry.LOGGER.error("Could not build the recipe viewer snapshot", error);
			return;
		}
		encoding = true;
		var registries = active.registryAccess();
		java.util.concurrent.CompletableFuture.supplyAsync(() -> ViewerSnapshotCodec.encode(snapshot, registries), ENCODER)
				.whenComplete((encoded, error) -> active.execute(() -> {
					encoding = false;
					if (server != active) return;
					if (error != null) {
						LittleChemistry.LOGGER.error("Could not encode the recipe viewer snapshot", error);
						return;
					}
					if (install(snapshot, encoded)) {
						for (ServerPlayer player : active.getPlayerList().getPlayers()) send(player);
					}
				}));
	}

	private static ViewerSnapshot buildSnapshot(MinecraftServer active) {
		if (vanilla == null) {
			ViewerSnapshotBuilder vanillaBuilder = new ViewerSnapshotBuilder();
			VanillaRecipeExport.declareCategories(vanillaBuilder);
			StationRecipeExport.declareCategories(vanillaBuilder);
			VanillaRecipeExport.exportRecipes(active, vanillaBuilder);
			SpecialRecipeExport.export(active, vanillaBuilder);
			StationRecipeExport.export(active, vanillaBuilder);
			VanillaRecipeExport.declareFuelCategory(vanillaBuilder);
			StationRecipeExport.exportFuels(active, vanillaBuilder, nativeItems());
			vanilla = vanillaBuilder.build(0);
		}
		ViewerSnapshotBuilder builder = new ViewerSnapshotBuilder();
		builder.addAll(vanilla);
		AiRecipeViewerExport.export(AiCraftingManager.active(), builder);
		VanillaRecipeExport.exportFuels(builder);
		return builder.build(++revision);
	}

	private static boolean install(ViewerSnapshot snapshot, byte[] encoded) {
		if (current != null && snapshot.revision() <= current.revision()) return false;
		if (encoded.length > RecipeViewerPayload.MAX_SNAPSHOT_BYTES) {
			LittleChemistry.LOGGER.error("Recipe viewer snapshot is too large to send ({} bytes)", encoded.length);
			return false;
		}
		current = new RecipeViewerPayload(snapshot.revision(), encoded);
		Map<String, ViewerSnapshot.Recipe> byId = new HashMap<>();
		for (ViewerSnapshot.Recipe recipe : snapshot.recipes()) byId.putIfAbsent(recipe.id(), recipe);
		synchronized (SENT) {
			SENT.put(snapshot.revision(), new Sent(snapshot, byId));
		}
		LittleChemistry.LOGGER.info("Recipe viewer snapshot {}: {} recipes in {} categories, {} bytes",
				snapshot.revision(), snapshot.recipes().size(), snapshot.categories().size(), encoded.length);
		return true;
	}

	private record Sent(ViewerSnapshot snapshot, Map<String, ViewerSnapshot.Recipe> recipes) {
	}

	/**
	 * A recipe as the snapshot of {@code revision} showed it, or null when that snapshot is gone. Lookups go by revision
	 * because invented recipe IDs are positional: the same ID may name another recipe in a newer snapshot.
	 */
	static ViewerSnapshot.Recipe sentRecipe(long revision, String id) {
		synchronized (SENT) {
			Sent sent = SENT.get(revision);
			return sent == null ? null : sent.recipes().get(id);
		}
	}

	static ViewerSnapshot.Category sentCategory(long revision, String id) {
		synchronized (SENT) {
			Sent sent = SENT.get(revision);
			return sent == null ? null : sent.snapshot().category(id);
		}
	}

	private static List<net.minecraft.world.item.Item> nativeItems() {
		List<net.minecraft.world.item.Item> items = new java.util.ArrayList<>();
		for (net.minecraft.world.item.Item item : net.minecraft.core.registries.BuiltInRegistries.ITEM) {
			if (item != net.minecraft.world.item.Items.AIR
					&& !com.yeyito.littlechemistry.content.DynamicContentObjects.isCarrierItem(item)) items.add(item);
		}
		return items;
	}

	private static void send(ServerPlayer player) {
		RecipeViewerPayload payload = current;
		if (payload != null && ServerPlayNetworking.canSend(player, RecipeViewerPayload.TYPE)) {
			ServerPlayNetworking.send(player, payload);
		}
	}
}
