package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.runtime.Engine;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Where each traveller entered each realm from, so leaving (by its portal, {@link DynamicDimensions#returnHome}, or
 * an evacuation when the realm is deleted) puts them back there. Kept per world in
 * {@code little-chemistry/realm-returns.json}; written when it changes (travel is rare).
 */
final class RealmReturns {
	private record Point(String dimension, double x, double y, double z, float yaw) {
	}

	private static final Map<String, Point> POINTS = new HashMap<>();
	private static @Nullable Path file;

	private RealmReturns() {
	}

	static synchronized void load(@Nullable MinecraftServer running) {
		POINTS.clear();
		file = null;
		if (running == null) return;
		file = RuntimeStorage.worldRoot(running).resolve("realm-returns.json");
		if (!Files.isRegularFile(file)) return;
		try {
			JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
			for (var entry : root.entrySet()) {
				JsonObject value = entry.getValue().getAsJsonObject();
				POINTS.put(entry.getKey(), new Point(value.get("dimension").getAsString(), value.get("x").getAsDouble(),
						value.get("y").getAsDouble(), value.get("z").getAsDouble(), value.get("yaw").getAsFloat()));
			}
		} catch (IOException | RuntimeException failure) {
			Engine.LOGGER.warn("Could not read realm return points", failure);
		}
	}

	private static String key(UUID entity, String realm) {
		return entity + "/" + realm;
	}

	/** Remembers where {@code entity} stands in {@code from} as its way home from {@code realm}. */
	static synchronized void remember(Entity entity, ServerLevel from, String realm) {
		remember(entity, from, realm, entity.position());
	}

	static synchronized void remember(Entity entity, ServerLevel from, String realm, Vec3 position) {
		if (file == null) load(from.getServer());
		POINTS.put(key(entity.getUUID(), realm), new Point(from.dimension().identifier().toString(), position.x,
				position.y, position.z, entity.getYRot()));
		save();
	}

	/** The way home from {@code realm}: the remembered point, else the player's spawn, else the world spawn. */
	static synchronized TeleportTransition homeTransition(Entity entity, ServerLevel realm) {
		MinecraftServer running = realm.getServer();
		if (file == null) load(running);
		String realmName = levelName(realm.dimension());
		Point point = POINTS.get(key(entity.getUUID(), realmName));
		if (point != null) {
			ServerLevel level = running.getLevel(ResourceKey.create(Registries.DIMENSION, Identifier.parse(point.dimension())));
			if (level != null && level != realm) {
				return new TeleportTransition(level, new Vec3(point.x(), point.y(), point.z()), Vec3.ZERO, point.yaw(),
						entity.getXRot(), RealmPortals.arrivalSound(null));
			}
		}
		if (entity instanceof ServerPlayer player) return TeleportTransition.createDefault(player, TeleportTransition.DO_NOTHING);
		ServerLevel overworld = running.overworld();
		BlockPos spawn = overworld.getRespawnData().pos();
		return new TeleportTransition(overworld, Vec3.atBottomCenterOf(overworld.getHeightmapPos(
				net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spawn)), Vec3.ZERO,
				entity.getYRot(), entity.getXRot(), TeleportTransition.DO_NOTHING);
	}

	/** The name return points use for a level: a realm's id, or any other level's full id. */
	static String levelName(ResourceKey<net.minecraft.world.level.Level> key) {
		String realm = RealmDefinitions.contentName(key);
		return realm != null ? realm : key.identifier().toString();
	}

	/** Whether {@code entity} has a way back remembered out of {@code level}. */
	static synchronized boolean hasReturn(Entity entity, ServerLevel level) {
		if (file == null) load(level.getServer());
		Point point = POINTS.get(key(entity.getUUID(), levelName(level.dimension())));
		return point != null && !point.dimension().equals(level.dimension().identifier().toString());
	}

	/** Forgets every return point into a deleted realm. */
	static synchronized void forgetRealm(String realm) {
		if (POINTS.keySet().removeIf(key -> key.endsWith("/" + realm))) save();
	}

	private static void save() {
		if (file == null) return;
		JsonObject root = new JsonObject();
		POINTS.forEach((key, point) -> {
			JsonObject value = new JsonObject();
			value.addProperty("dimension", point.dimension());
			value.addProperty("x", point.x());
			value.addProperty("y", point.y());
			value.addProperty("z", point.z());
			value.addProperty("yaw", point.yaw());
			root.add(key, value);
		});
		try {
			Files.createDirectories(file.getParent());
			Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temporary, root.toString(), StandardCharsets.UTF_8);
			Files.move(temporary, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING,
					java.nio.file.StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException failure) {
			Engine.LOGGER.warn("Could not save realm return points", failure);
		}
	}

	static boolean isLevel(Level level, String dimension) {
		return level.dimension().identifier().toString().equals(dimension);
	}
}
