package com.yeyito.littlechemistry.dimension;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.yeyito.littlechemistry.dimension.mixin.RealmClockManagerAccessor;
import net.minecraft.core.Holder;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.clock.ClockState;
import net.minecraft.world.clock.PackedClockStates;
import net.minecraft.world.clock.WorldClock;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Saved state of runtime realm clocks ({@code little-chemistry/realm-clocks.json}); see {@link RealmCarrierPool}. */
public final class RealmClocks {
	private static final Map<Integer, ClockState> STATES = new HashMap<>();
	private static @Nullable Path file;

	private RealmClocks() {
	}

	static synchronized void load(@Nullable MinecraftServer server) {
		STATES.clear();
		file = server == null ? null
				: RealmFiles.file(server, "realm-clocks.json");
		if (file == null || !Files.isRegularFile(file)) return;
		try {
			JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
			for (var entry : root.entrySet()) {
				ClockState.CODEC.parse(JsonOps.INSTANCE, entry.getValue()).result()
						.ifPresent(state -> STATES.put(Integer.parseInt(entry.getKey()), state));
			}
		} catch (IOException | RuntimeException failure) {
			RealmFiles.LOGGER.warn("Could not read realm clocks", failure);
		}
	}

	/** Loads the saved state of runtime clock {@code slot} into its new server instance. */
	static synchronized void restore(MinecraftServer server, int slot, Holder<WorldClock> clock) {
		ClockState state = STATES.get(slot);
		var instance = ((RealmClockManagerAccessor) server.clockManager()).littlechemistry$clocks().get(clock);
		if (state != null && instance != null) instance.loadFrom(state);
	}

	/** Removes runtime realm clocks from a vanilla save, recording them here instead; null when there are none. */
	public static synchronized @Nullable PackedClockStates split(PackedClockStates packed) {
		Map<Holder<WorldClock>, ClockState> kept = new LinkedHashMap<>();
		boolean changed = false;
		for (var entry : packed.clocks().entrySet()) {
			int slot = runtimeSlot(entry.getKey());
			if (slot < 0) {
				kept.put(entry.getKey(), entry.getValue());
			} else {
				STATES.put(slot, entry.getValue());
				changed = true;
			}
		}
		if (!changed) return null;
		save();
		return new PackedClockStates(kept);
	}

	private static int runtimeSlot(Holder<WorldClock> clock) {
		var key = clock.unwrapKey().orElse(null);
		if (key == null || !key.identifier().getNamespace().equals(RealmFiles.NAMESPACE)) return -1;
		String path = key.identifier().getPath();
		if (!path.startsWith("realm_")) return -1;
		try {
			int slot = Integer.parseInt(path.substring("realm_".length()));
			return slot >= RealmCarrierPool.DATA_SLOTS ? slot : -1;
		} catch (NumberFormatException notASlot) {
			return -1;
		}
	}

	private static void save() {
		if (file == null) return;
		JsonObject root = new JsonObject();
		STATES.forEach((slot, state) -> {
			JsonElement value = ClockState.CODEC.encodeStart(JsonOps.INSTANCE, state).result().orElse(null);
			if (value != null) root.add(Integer.toString(slot), value);
		});
		try {
			Files.createDirectories(file.getParent());
			Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temporary, root.toString(), StandardCharsets.UTF_8);
			Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException failure) {
			RealmFiles.LOGGER.warn("Could not save realm clocks", failure);
		}
	}
}
