package com.yeyito.littlechemistry.villager;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Settings for talking villagers, from {@code config/little-chemistry/villagers.json} (written with the defaults when
 * missing). The model, effort, and every message limit are the NPC chat's ({@code npcs.json}).
 *
 * @param enabled          villagers and wandering traders talk at all
 * @param wanderingTraders wandering traders talk too
 * @param quests           villagers may give quests
 * @param maxOpenQuests    open villager quests per player at once
 * @param questsPerDay     quests one villager gives one player per in-game day
 * @param questDays        in-game days before an unfinished villager quest is dropped
 */
public record VillagerTalkConfig(boolean enabled, boolean wanderingTraders, boolean quests, int maxOpenQuests,
		int questsPerDay, int questDays) {
	public static final VillagerTalkConfig DEFAULTS = new VillagerTalkConfig(true, true, true, 3, 2, 7);
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public VillagerTalkConfig {
		maxOpenQuests = Math.max(0, Math.min(20, maxOpenQuests));
		questsPerDay = Math.max(0, Math.min(20, questsPerDay));
		questDays = Math.max(1, Math.min(365, questDays));
	}

	public static VillagerTalkConfig load(Path file) {
		JsonObject merged = GSON.toJsonTree(DEFAULTS).getAsJsonObject();
		JsonObject read = new JsonObject();
		try {
			if (Files.isRegularFile(file)) {
				JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
				if (parsed instanceof JsonObject object) read = object;
			}
		} catch (IOException | RuntimeException unreadable) {
			return DEFAULTS;
		}
		for (String key : read.keySet()) {
			if (merged.has(key) && read.get(key).isJsonPrimitive()) merged.add(key, read.get(key));
		}
		VillagerTalkConfig config;
		try {
			config = GSON.fromJson(merged, VillagerTalkConfig.class);
		} catch (RuntimeException invalid) {
			config = DEFAULTS;
		}
		if (!read.keySet().equals(merged.keySet())) {
			try {
				Files.createDirectories(file.getParent());
				Files.writeString(file, GSON.toJson(GSON.toJsonTree(config)) + "\n", StandardCharsets.UTF_8);
			} catch (IOException ignored) {
				// The defaults still apply.
			}
		}
		return config;
	}
}
