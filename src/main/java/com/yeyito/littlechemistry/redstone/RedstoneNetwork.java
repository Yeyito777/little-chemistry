package com.yeyito.littlechemistry.redstone;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Server-side engine behind {@link Wireless} and {@link RedstoneParts#pulse}: wireless bindings of placed generated
 * blocks to channels and pending pulse resets, ticked once per server tick and saved in
 * {@code <world>/little-chemistry/redstone-parts.json}. A binding whose block is gone (broken, replaced, its invention
 * deleted) is dropped the next time its chunk is loaded. Senders in unloaded chunks keep transmitting their last power;
 * receivers in unloaded chunks catch up when loaded.
 */
public final class RedstoneNetwork {
	public static final int MAX_BINDINGS = 4096;
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final long SAVE_INTERVAL_TICKS = 100;

	enum Role { SENDER, TRANSMITTER, RECEIVER }

	record Key(ResourceKey<Level> dimension, BlockPos position) {
	}

	static final class Binding {
		final Key key;
		final String channel;
		final Role role;
		int power;
		int applied = -1;

		Binding(Key key, String channel, Role role, int power) {
			this.key = key;
			this.channel = channel;
			this.role = role;
			this.power = power;
		}
	}

	record Pulse(Key key, long until) {
	}

	private static volatile RedstoneNetwork active;

	private final MinecraftServer server;
	private final Path file;
	private final Map<Key, Binding> bindings = new LinkedHashMap<>();
	private final Map<Key, Pulse> pulses = new HashMap<>();
	private Map<String, Integer> channelPower = Map.of();
	private boolean dirty;
	private long lastSave;

	private RedstoneNetwork(MinecraftServer server, Path file) {
		this.server = server;
		this.file = file;
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			RedstoneNetwork network = new RedstoneNetwork(server, RuntimeStorage.worldRoot(server).resolve("redstone-parts.json"));
			network.load();
			active = network;
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			RedstoneNetwork network = active;
			if (network != null && network.server == server) network.save();
			active = null;
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			RedstoneNetwork network = active;
			if (network != null && network.server == server) network.tick();
		});
	}

	static RedstoneNetwork require(ServerLevel level) {
		RedstoneNetwork network = active;
		if (network == null || network.server != level.getServer()) {
			throw new IllegalStateException("Redstone parts run on the server while a world is loaded");
		}
		return network;
	}

	static @Nullable RedstoneNetwork current() {
		return active;
	}

	// ---- Wireless ----

	void bind(ServerLevel level, BlockPos position, String channel, Role role, int power) {
		requireGenerated(level, position);
		Key key = new Key(level.dimension(), position.immutable());
		Binding existing = bindings.get(key);
		if (existing != null && existing.role == role && existing.channel.equals(channel)) {
			if (role == Role.TRANSMITTER && existing.power != power) {
				existing.power = power;
				dirty = true;
			}
			return;
		}
		if (existing == null && bindings.size() >= MAX_BINDINGS) {
			throw new IllegalStateException("This world already has " + MAX_BINDINGS + " wireless redstone blocks");
		}
		Binding binding = new Binding(key, channel, role, role == Role.TRANSMITTER ? power : 0);
		if (role == Role.SENDER) binding.power = level.getBestNeighborSignal(position);
		bindings.put(key, binding);
		dirty = true;
		recomputeChannels();
		if (role == Role.RECEIVER) applyReceiver(level, binding);
		else refreshReceivers(channel);
		if (existing != null && !existing.channel.equals(channel)) refreshReceivers(existing.channel);
	}

	void unbind(ServerLevel level, BlockPos position) {
		Binding removed = bindings.remove(new Key(level.dimension(), position));
		if (removed == null) return;
		dirty = true;
		recomputeChannels();
		refreshReceivers(removed.channel);
		if (removed.role == Role.RECEIVER && level.getBlockEntity(position) instanceof DynamicBlockEntity entity) {
			entity.setRedstoneOutputEverywhere(0);
		}
	}

	@Nullable Binding binding(ServerLevel level, BlockPos position) {
		return bindings.get(new Key(level.dimension(), position));
	}

	int power(String channel) {
		return channelPower.getOrDefault(channel, 0);
	}

	Map<String, Integer> channels() {
		return channelPower;
	}

	List<Binding> bindingsSnapshot() {
		return List.copyOf(bindings.values());
	}

	// ---- Pulses ----

	void pulse(ServerLevel level, BlockPos position, long until) {
		Key key = new Key(level.dimension(), position.immutable());
		pulses.put(key, new Pulse(key, until));
		dirty = true;
	}

	// ---- Tick ----

	void tick() {
		boolean changed = false;
		for (Iterator<Binding> iterator = bindings.values().iterator(); iterator.hasNext(); ) {
			Binding binding = iterator.next();
			if (binding.role == Role.RECEIVER) continue;
			ServerLevel level = server.getLevel(binding.key.dimension);
			if (level == null) {
				iterator.remove();
				changed = true;
				continue;
			}
			BlockPos position = binding.key.position;
			if (!level.isLoaded(position)) continue;
			if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity)) {
				iterator.remove();
				changed = true;
				continue;
			}
			if (binding.role == Role.SENDER) {
				int power = level.getBestNeighborSignal(position);
				if (power != binding.power) {
					binding.power = power;
					changed = true;
				}
			}
		}
		if (changed) {
			dirty = true;
			recomputeChannels();
		}
		for (Iterator<Binding> iterator = bindings.values().iterator(); iterator.hasNext(); ) {
			Binding binding = iterator.next();
			if (binding.role != Role.RECEIVER) continue;
			ServerLevel level = server.getLevel(binding.key.dimension);
			if (level == null) {
				iterator.remove();
				dirty = true;
				continue;
			}
			if (!level.isLoaded(binding.key.position)) {
				binding.applied = -1;
				continue;
			}
			if (!(level.getBlockEntity(binding.key.position) instanceof DynamicBlockEntity)) {
				iterator.remove();
				dirty = true;
				continue;
			}
			if (binding.applied != power(binding.channel)) applyReceiver(level, binding);
		}
		if (!pulses.isEmpty()) tickPulses();
		long now = server.getTickCount();
		if (dirty && now - lastSave >= SAVE_INTERVAL_TICKS) {
			lastSave = now;
			save();
		}
	}

	private void tickPulses() {
		for (Iterator<Pulse> iterator = pulses.values().iterator(); iterator.hasNext(); ) {
			Pulse pulse = iterator.next();
			ServerLevel level = server.getLevel(pulse.key.dimension);
			if (level == null) {
				iterator.remove();
				continue;
			}
			if (level.getGameTime() < pulse.until || !level.isLoaded(pulse.key.position)) continue;
			iterator.remove();
			dirty = true;
			if (level.getBlockEntity(pulse.key.position) instanceof DynamicBlockEntity entity) {
				Binding binding = bindings.get(pulse.key);
				entity.setRedstoneOutputEverywhere(binding != null && binding.role == Role.RECEIVER
						? power(binding.channel) : 0);
			}
		}
	}

	private void applyReceiver(ServerLevel level, Binding binding) {
		if (!level.isLoaded(binding.key.position)) return;
		if (!(level.getBlockEntity(binding.key.position) instanceof DynamicBlockEntity entity)) return;
		int power = power(binding.channel);
		entity.setRedstoneOutputEverywhere(power);
		binding.applied = power;
	}

	private void refreshReceivers(String channel) {
		for (Binding binding : bindings.values()) {
			if (binding.role == Role.RECEIVER && binding.channel.equals(channel)) binding.applied = -1;
		}
	}

	private void recomputeChannels() {
		Map<String, Integer> powers = new TreeMap<>();
		for (Binding binding : bindings.values()) {
			if (binding.role == Role.RECEIVER) {
				powers.putIfAbsent(binding.channel, 0);
				continue;
			}
			powers.merge(binding.channel, binding.power, Math::max);
		}
		channelPower = Map.copyOf(powers);
	}

	private static void requireGenerated(ServerLevel level, BlockPos position) {
		if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity)) {
			throw new IllegalArgumentException("Wireless redstone binds placed generated blocks; none is at "
					+ position.toShortString());
		}
	}

	// ---- Persistence ----

	private void load() {
		if (!Files.isRegularFile(file)) return;
		try {
			JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
			for (JsonElement element : root.getAsJsonArray("bindings")) {
				JsonObject entry = element.getAsJsonObject();
				Key key = key(entry);
				Role role = Role.valueOf(entry.get("role").getAsString());
				Binding binding = new Binding(key, entry.get("channel").getAsString(), role,
						entry.has("power") ? entry.get("power").getAsInt() : 0);
				bindings.put(key, binding);
			}
			if (root.has("pulses")) {
				for (JsonElement element : root.getAsJsonArray("pulses")) {
					JsonObject entry = element.getAsJsonObject();
					Key key = key(entry);
					pulses.put(key, new Pulse(key, entry.get("until").getAsLong()));
				}
			}
			recomputeChannels();
		} catch (IOException | RuntimeException failure) {
			LOGGER.warn("Could not read {}; wireless redstone starts empty", file, failure);
			bindings.clear();
			pulses.clear();
		}
	}

	private static Key key(JsonObject entry) {
		return new Key(ResourceKey.create(Registries.DIMENSION, Identifier.parse(entry.get("dimension").getAsString())),
				new BlockPos(entry.get("x").getAsInt(), entry.get("y").getAsInt(), entry.get("z").getAsInt()));
	}

	private static void write(JsonObject entry, Key key) {
		entry.addProperty("dimension", key.dimension.identifier().toString());
		entry.addProperty("x", key.position.getX());
		entry.addProperty("y", key.position.getY());
		entry.addProperty("z", key.position.getZ());
	}

	void save() {
		JsonObject root = new JsonObject();
		JsonArray bindingArray = new JsonArray();
		for (Binding binding : bindings.values()) {
			JsonObject entry = new JsonObject();
			write(entry, binding.key);
			entry.addProperty("channel", binding.channel);
			entry.addProperty("role", binding.role.name());
			if (binding.role != Role.RECEIVER) entry.addProperty("power", binding.power);
			bindingArray.add(entry);
		}
		root.add("bindings", bindingArray);
		JsonArray pulseArray = new JsonArray();
		for (Pulse pulse : pulses.values()) {
			JsonObject entry = new JsonObject();
			write(entry, pulse.key);
			entry.addProperty("until", pulse.until);
			pulseArray.add(entry);
		}
		root.add("pulses", pulseArray);
		try {
			Files.createDirectories(file.getParent());
			Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temporary, GSON.toJson(root), StandardCharsets.UTF_8);
			Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			dirty = false;
		} catch (IOException failure) {
			LOGGER.warn("Could not save {}", file, failure);
		}
	}

	static List<String> describe(RedstoneNetwork network) {
		List<String> lines = new ArrayList<>();
		for (Binding binding : network.bindings.values()) {
			lines.add(binding.role.name().toLowerCase(java.util.Locale.ROOT) + " " + binding.channel + " at "
					+ binding.key.position.toShortString() + " (" + binding.key.dimension.identifier() + ") power "
					+ (binding.role == Role.RECEIVER ? network.power(binding.channel) : binding.power));
		}
		return lines;
	}
}
