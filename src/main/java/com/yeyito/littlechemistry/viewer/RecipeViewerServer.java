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

import java.util.List;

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

	private RecipeViewerServer() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().registerLarge(RecipeViewerPayload.TYPE, RecipeViewerPayload.CODEC,
				RecipeViewerPayload.MAX_SNAPSHOT_BYTES + 1024);
		PayloadTypeRegistry.serverboundPlay().register(com.yeyito.littlechemistry.network.RecipeViewerGivePayload.TYPE,
				com.yeyito.littlechemistry.network.RecipeViewerGivePayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(com.yeyito.littlechemistry.network.RecipeViewerGivePayload.TYPE,
				(payload, context) -> RecipeViewerCheats.give(context.player(), payload.stack()));
		ServerLifecycleEvents.SERVER_STARTED.register(started -> {
			server = started;
			vanilla = null;
			current = null;
			revision = System.currentTimeMillis();
			markDirty();
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			if (server != stopped) return;
			server = null;
			vanilla = null;
			current = null;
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
			if (!dirty) return;
			if (rebuild()) {
				for (ServerPlayer player : ticking.getPlayerList().getPlayers()) send(player);
			}
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, joined) -> {
			if (joined != server) return;
			if (dirty || current == null) rebuild();
			send(handler.getPlayer());
		});
	}

	/** Called whenever invented recipes are persisted; the snapshot is rebuilt at the end of the tick. */
	public static void markDirty() {
		dirty = true;
	}

	private static boolean rebuild() {
		MinecraftServer active = server;
		if (active == null) return false;
		dirty = false;
		try {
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
			ViewerSnapshot snapshot = builder.build(++revision);
			byte[] encoded = ViewerSnapshotCodec.encode(snapshot, active.registryAccess());
			if (encoded.length > RecipeViewerPayload.MAX_SNAPSHOT_BYTES) {
				LittleChemistry.LOGGER.error("Recipe viewer snapshot is too large to send ({} bytes)", encoded.length);
				return false;
			}
			current = new RecipeViewerPayload(snapshot.revision(), encoded);
			LittleChemistry.LOGGER.info("Recipe viewer snapshot {}: {} recipes in {} categories, {} bytes",
					snapshot.revision(), snapshot.recipes().size(), snapshot.categories().size(), encoded.length);
			return true;
		} catch (RuntimeException error) {
			LittleChemistry.LOGGER.error("Could not build the recipe viewer snapshot", error);
			return false;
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
