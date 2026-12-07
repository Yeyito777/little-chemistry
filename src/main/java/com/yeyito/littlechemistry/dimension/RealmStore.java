package com.yeyito.littlechemistry.dimension;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.behavior.DynamicBehaviorSource;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import com.yeyito.littlechemistry.content.DynamicItemProperties;
import com.yeyito.littlechemistry.content.DynamicItemVisuals;
import com.yeyito.littlechemistry.content.DynamicRarity;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Rarity;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Standalone realms: realms that exist on their own, made by host code, commands, or generated behaviors at runtime
 * ({@link Realms#create}), rather than opened by an invention. Kept per world in {@code little-chemistry/realms.json},
 * sent to every client (they bind the realm's carrier like a catalog realm's), and live in the same carrier pool.
 * An entry may name an owner content: deleting that content deletes the realm.
 */
public final class RealmStore {
	/** One standalone realm. */
	public record Entry(String id, String displayName, DynamicDimensionSpec spec, @Nullable String owner) {
		public Entry {
			if (id == null || !id.matches("[a-z0-9_]{1,64}")) throw new IllegalArgumentException("Realm id must be [a-z0-9_]{1,64}: " + id);
			if (displayName == null || displayName.isBlank()) displayName = id;
			if (owner != null && owner.isBlank()) owner = null;
		}
	}

	/** Realms per payload (a payload carries their JSON). */
	private static final int BATCH = 48;
	private static final String FILE = "realms.json";
	private static final Map<String, Entry> SERVER = new LinkedHashMap<>();
	private static final Map<String, Entry> CLIENT = new LinkedHashMap<>();
	private static volatile List<DynamicContentDefinition> serverDefinitions = List.of();
	private static volatile List<DynamicContentDefinition> clientDefinitions = List.of();
	private static @Nullable Path file;

	private RealmStore() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().registerLarge(Payload.TYPE, Payload.CODEC, 4 * 1024 * 1024);
		PayloadTypeRegistry.clientboundPlay().register(Pool.TYPE, Pool.CODEC);
		RealmSlots.setExtraUsed(RealmStore::usedSlots);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sendAll(handler.player));
	}

	// ---- server

	static synchronized void load(@Nullable MinecraftServer server) {
		SERVER.clear();
		file = server == null ? null : RealmFiles.file(server, FILE);
		if (file != null && Files.isRegularFile(file)) {
			try {
				JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
				for (JsonElement element : root.getAsJsonArray("realms")) {
					try {
						Entry entry = decode(element.getAsJsonObject());
						SERVER.put(entry.id(), entry);
					} catch (RuntimeException broken) {
						RealmFiles.LOGGER.error("Skipping a standalone realm that does not load: {}", broken.getMessage());
					}
				}
			} catch (IOException | RuntimeException failure) {
				RealmFiles.LOGGER.error("Could not read standalone realms from {}", file, failure);
			}
		}
		serverDefinitions = definitions(SERVER.values());
	}

	private static void save() {
		if (file == null) return;
		JsonObject root = new JsonObject();
		JsonArray realms = new JsonArray();
		for (Entry entry : SERVER.values()) realms.add(encode(entry));
		root.add("realms", realms);
		try {
			Files.createDirectories(file.getParent());
			Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temporary, root.toString(), StandardCharsets.UTF_8);
			Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException failure) {
			RealmFiles.LOGGER.warn("Could not save standalone realms", failure);
		}
	}

	static synchronized @Nullable Entry get(String id) {
		return SERVER.get(id);
	}

	static synchronized List<Entry> entries() {
		return List.copyOf(SERVER.values());
	}

	static synchronized Set<Integer> usedSlots() {
		Set<Integer> used = new HashSet<>();
		for (Entry entry : SERVER.values()) used.add(entry.spec().slot());
		return used;
	}

	/** Adds or replaces a realm (its slot is assigned here when it has none). Server thread. */
	static synchronized Entry put(MinecraftServer server, Entry entry) {
		return putAll(server, List.of(entry)).getFirst();
	}

	/**
	 * Adds or replaces realms with one save and one broadcast. Stops at the first realm that fails (those before it
	 * are kept) and throws its problem.
	 */
	static synchronized List<Entry> putAll(MinecraftServer server, List<Entry> entries) {
		List<Entry> stored = new ArrayList<>();
		try {
			for (Entry entry : entries) stored.add(store(server, entry));
		} finally {
			if (!stored.isEmpty()) {
				serverDefinitions = definitions(SERVER.values());
				save();
				broadcast(server, stored, List.of());
			}
		}
		return stored;
	}

	private static Entry store(MinecraftServer server, Entry entry) {
		Entry existing = SERVER.get(entry.id());
		DynamicDimensionSpec spec = entry.spec();
		if (existing != null) {
			spec = spec.withSlot(existing.spec().slot());
		} else {
			if (DynamicContentCatalog.find(entry.id()) != null) {
				throw new IllegalArgumentException("A generated content is already called " + entry.id());
			}
			java.util.List<Integer> released = RealmSlots.readReleased(RealmFiles.file(server, RealmSlots.FILE));
			int slot = RealmSlots.choose(DynamicContentCatalog.definitions(), released);
			if (slot < 0) throw new IllegalArgumentException(RealmSlots.full());
			if (released.remove(Integer.valueOf(slot))) {
				try {
					RealmSlots.writeReleased(RealmFiles.file(server, RealmSlots.FILE), released);
				} catch (IOException ignored) {
					// Only the reuse order is lost.
				}
			}
			spec = spec.withSlot(slot);
		}
		Entry stored = new Entry(entry.id(), entry.displayName(), spec, entry.owner());
		definition(stored); // validates as a definition before anything changes
		SERVER.put(stored.id(), stored);
		return stored;
	}

	/** Removes a realm; its slot is released. Server thread. */
	static synchronized boolean remove(MinecraftServer server, String id) {
		Entry removed = SERVER.remove(id);
		if (removed == null) return false;
		serverDefinitions = definitions(SERVER.values());
		save();
		List<Integer> released = RealmSlots.readReleased(RealmFiles.file(server, RealmSlots.FILE));
		released.remove(Integer.valueOf(removed.spec().slot()));
		released.add(removed.spec().slot());
		try {
			RealmSlots.writeReleased(RealmFiles.file(server, RealmSlots.FILE), released);
		} catch (IOException ignored) {
			// Only the reuse order is lost.
		}
		broadcast(server, List.of(), List.of(id));
		return true;
	}

	/** Ids of realms owned by contents no longer in {@code names}. */
	static synchronized List<String> orphans(Set<String> names) {
		List<String> result = new ArrayList<>();
		for (Entry entry : SERVER.values()) if (entry.owner() != null && !names.contains(entry.owner())) result.add(entry.id());
		return result;
	}

	/** Realm definitions of this side (server, or client when no server runs here). */
	static List<DynamicContentDefinition> definitions(boolean client) {
		return client ? clientDefinitions : serverDefinitions;
	}

	// ---- definitions

	private static List<DynamicContentDefinition> definitions(java.util.Collection<Entry> entries) {
		List<DynamicContentDefinition> result = new ArrayList<>();
		for (Entry entry : entries) {
			try {
				result.add(definition(entry));
			} catch (RuntimeException broken) {
				RealmFiles.LOGGER.error("Standalone realm {} is unavailable: {}", entry.id(), broken.getMessage());
			}
		}
		return List.copyOf(result);
	}

	/**
	 * The realm as a definition for the realm engine (never registered as content): a bare item named after the realm
	 * that carries its spec.
	 */
	static DynamicContentDefinition definition(Entry entry) {
		return new DynamicContentDefinition(DynamicContentType.ITEM, entry.id(), entry.displayName(), "A realm.",
				DynamicRarity.COMMON, 0L, "0".repeat(64), null, null, null, null,
				DynamicItemProperties.ordinary(1, Rarity.COMMON, false, 0, 0), null,
				DynamicBehaviorSource.completeLegacySource(null), null, List.of(), null, null, null, DynamicItemVisuals.NONE,
				null, null, null, null, null, List.of(), null, null, null, null, null, null, null, null, null, null, null,
				entry.spec());
	}

	static boolean isStandalone(String name) {
		synchronized (RealmStore.class) {
			if (SERVER.containsKey(name)) return true;
			return CLIENT.containsKey(name);
		}
	}

	// ---- json

	static JsonObject encode(Entry entry) {
		JsonObject value = new JsonObject();
		value.addProperty("id", entry.id());
		value.addProperty("name", entry.displayName());
		if (entry.owner() != null) value.addProperty("owner", entry.owner());
		value.add("spec", RealmJson.encode(entry.spec()));
		return value;
	}

	static Entry decode(JsonObject value) {
		return new Entry(value.get("id").getAsString(), value.has("name") ? value.get("name").getAsString() : null,
				RealmJson.decode(value.getAsJsonObject("spec")), value.has("owner") ? value.get("owner").getAsString() : null);
	}

	// ---- sync

	private static void sendAll(ServerPlayer player) {
		List<Entry> all = entries();
		if (all.isEmpty()) {
			ServerPlayNetworking.send(player, new Payload(true, "[]", "[]"));
			return;
		}
		for (int from = 0; from < all.size(); from += BATCH) {
			List<Entry> batch = all.subList(from, Math.min(all.size(), from + BATCH));
			ServerPlayNetworking.send(player, payload(from == 0, batch, List.of()));
		}
	}

	private static void broadcast(MinecraftServer server, List<Entry> upserts, List<String> removals) {
		Payload payload = payload(false, upserts, removals);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) ServerPlayNetworking.send(player, payload);
	}

	private static Payload payload(boolean reset, List<Entry> upserts, List<String> removals) {
		JsonArray values = new JsonArray();
		for (Entry entry : upserts) values.add(encode(entry));
		JsonArray removed = new JsonArray();
		for (String id : removals) removed.add(id);
		return new Payload(reset, values.toString(), removed.toString());
	}

	/** Client: applies a payload; returns whether anything changed. */
	public static boolean acceptClient(Payload payload) {
		synchronized (RealmStore.class) {
			if (payload.reset()) CLIENT.clear();
			for (JsonElement element : JsonParser.parseString(payload.removed()).getAsJsonArray()) CLIENT.remove(element.getAsString());
			for (JsonElement element : JsonParser.parseString(payload.realms()).getAsJsonArray()) {
				try {
					Entry entry = decode(element.getAsJsonObject());
					CLIENT.put(entry.id(), entry);
				} catch (RuntimeException broken) {
					RealmFiles.LOGGER.error("Ignoring a standalone realm the client cannot read: {}", broken.getMessage());
				}
			}
			clientDefinitions = definitions(CLIENT.values());
		}
		DynamicDimensions.recompute();
		return true;
	}

	/** Client: forgets everything (disconnect). */
	public static void clearClient() {
		synchronized (RealmStore.class) {
			CLIENT.clear();
			clientDefinitions = List.of();
		}
	}

	/** Server: tells every client the carrier pool grew (before any packet can name a new carrier). */
	static void broadcastPool(MinecraftServer server, int size) {
		Pool payload = new Pool(size);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) ServerPlayNetworking.send(player, payload);
	}

	/** Client side of {@link Pool}: grows this client's carriers; set by the client entrypoint. */
	public static volatile java.util.function.@Nullable IntConsumer clientPoolGrowth;

	/**
	 * The server's carrier pool size. Packets are decoded on the network thread in order, and later ones (clock time,
	 * chunks) may name the new carriers, so the client grows its registries while decoding this one, before reading on.
	 */
	public record Pool(int size) implements CustomPacketPayload {
		public static final Type<Pool> TYPE = new Type<>(RealmFiles.id("realm_pool"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Pool> CODEC = CustomPacketPayload.codec(Pool::write, Pool::read);

		private static Pool read(RegistryFriendlyByteBuf buffer) {
			Pool pool = new Pool(buffer.readVarInt());
			java.util.function.IntConsumer growth = clientPoolGrowth;
			if (growth != null) growth.accept(Math.min(pool.size(), DynamicDimensionSpec.SLOTS));
			return pool;
		}

		private void write(RegistryFriendlyByteBuf buffer) {
			buffer.writeVarInt(size);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Standalone realms for a client: a batch of upserts and removals, or the whole set when {@code reset}. */
	public record Payload(boolean reset, String realms, String removed) implements CustomPacketPayload {
		public static final Type<Payload> TYPE = new Type<>(RealmFiles.id("realms"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = CustomPacketPayload.codec(Payload::write, Payload::read);

		private static Payload read(RegistryFriendlyByteBuf buffer) {
			return new Payload(buffer.readBoolean(), buffer.readUtf(4 * 1024 * 1024), buffer.readUtf(1024 * 1024));
		}

		private void write(RegistryFriendlyByteBuf buffer) {
			buffer.writeBoolean(reset);
			buffer.writeUtf(realms, 4 * 1024 * 1024);
			buffer.writeUtf(removed, 1024 * 1024);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}
}
