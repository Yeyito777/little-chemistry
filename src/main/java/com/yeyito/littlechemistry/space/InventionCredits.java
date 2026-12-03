package com.yeyito.littlechemistry.space;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Per-world record of who discovered each invention, read by the ending's credits. */
public final class InventionCredits {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private InventionCredits() {
	}

	private static Path file(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("little-chemistry").resolve("inventions.json");
	}

	/** Records the players who asked for {@code definition} as its discoverers; the first recording wins. */
	public static synchronized void record(MinecraftServer server, DynamicContentDefinition definition,
			Collection<UUID> requesters) {
		if (server == null || definition == null || requesters == null || requesters.isEmpty()) return;
		List<String> names = new ArrayList<>();
		for (UUID id : requesters) {
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player != null) names.add(player.getPlainTextName());
		}
		if (names.isEmpty()) return;
		try {
			Path target = file(server);
			JsonObject root = read(target);
			if (root.has(definition.name())) return;
			JsonObject entry = new JsonObject();
			entry.addProperty("inventor", String.join(" & ", names));
			entry.addProperty("discoveredAt", System.currentTimeMillis());
			root.add(definition.name(), entry);
			Files.createDirectories(target.getParent());
			Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
			Files.writeString(temporary, GSON.toJson(root), StandardCharsets.UTF_8);
			Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException | RuntimeException failure) {
			// Credits fall back to listing the invention without a discoverer.
			LittleChemistry.LOGGER.debug("Could not record who discovered {}", definition.name(), failure);
		}
	}

	/** Every invention in this world, with its discoverer where one was recorded. */
	public static synchronized List<SpaceCredits.Candidate> candidates(MinecraftServer server) {
		DynamicContentManager manager = DynamicContentManager.active();
		if (manager == null) return List.of();
		JsonObject root;
		try {
			root = read(file(server));
		} catch (IOException | RuntimeException unreadable) {
			root = new JsonObject();
		}
		List<SpaceCredits.Candidate> candidates = new ArrayList<>();
		for (DynamicContentDefinition definition : manager.definitions()) {
			String inventor = null;
			long discoveredAt = 0;
			if (root.get(definition.name()) instanceof JsonObject entry) {
				if (entry.has("inventor")) inventor = entry.get("inventor").getAsString();
				if (entry.has("discoveredAt")) discoveredAt = entry.get("discoveredAt").getAsLong();
			}
			int rarity = definition.rarityTier() == null ? 0 : definition.rarityTier().ordinal();
			candidates.add(new SpaceCredits.Candidate(definition.displayName(), rarity, inventor, discoveredAt));
		}
		return candidates;
	}

	private static JsonObject read(Path source) throws IOException {
		if (!Files.isRegularFile(source)) return new JsonObject();
		return JsonParser.parseString(Files.readString(source, StandardCharsets.UTF_8)).getAsJsonObject();
	}
}
