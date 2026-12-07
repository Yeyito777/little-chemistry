package com.yeyito.littlechemistry.npc;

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
 * Server limits and model choice for NPC chat, from {@code config/little-chemistry/npcs.json} (written with the
 * defaults when missing; missing keys keep their defaults). {@code /lcnpc reload} re-reads it.
 *
 * @param enabled                 NPC chat on at all
 * @param model                   Exocortex model id for NPC replies (Sonnet at low effort: Haiku misjudged riddles
 *                                and promised actions it could not take)
 * @param effort                  its reasoning effort
 * @param credits                 {@code never}: subscription accounts only; {@code allow}: Claude API credits when
 *                                every subscription is at its limit
 * @param maxReplyChars           longest line an NPC may say (longer replies are cut at a sentence)
 * @param maxPlayerChars          longest message a player may send
 * @param maxTurnsPerConversation player messages per conversation before the NPC ends it
 * @param idleSeconds             a conversation with no message for this long is closed
 * @param maxDistance             a conversation ends when the player is farther than this (blocks)
 * @param playerCooldownSeconds   minimum time between one player's messages
 * @param playerMessagesPerHour   messages per player per hour, over all NPCs
 * @param globalMessagesPerHour   messages per hour on the whole server
 * @param maxConcurrentReplies    model replies running at once on the server
 * @param maxConversations        open conversations on the server at once
 * @param chatRange               players within this many blocks also see the NPC's lines in chat (0: only the
 *                                player it talks to)
 * @param bubbles                 show the NPC's lines as a speech bubble above its head
 * @param memoryChars             longest per-player memory an NPC keeps
 * @param worldSummaryEntries     invented things listed in the world summary an NPC may read
 * @param replyTimeoutSeconds     a reply taking longer is abandoned
 */
public record NpcConfig(boolean enabled, String model, String effort, String credits, int maxReplyChars,
		int maxPlayerChars, int maxTurnsPerConversation, int idleSeconds, double maxDistance, double playerCooldownSeconds,
		int playerMessagesPerHour, int globalMessagesPerHour, int maxConcurrentReplies, int maxConversations,
		double chatRange, boolean bubbles, int memoryChars, int worldSummaryEntries, int replyTimeoutSeconds) {
	public static final NpcConfig DEFAULTS = new NpcConfig(true, "claude-sonnet-5-5", "low", "never", 280, 200, 16, 120,
			10, 2, 60, 400, 4, 16, 16, true, 500, 40, 45);
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public NpcConfig {
		model = model == null || model.isBlank() ? DEFAULTS == null ? "claude-sonnet-5-5" : DEFAULTS.model : model.strip();
		effort = effort == null || effort.isBlank() ? "low" : effort.strip();
		credits = "allow".equals(credits) ? "allow" : "never";
		maxReplyChars = clamp(maxReplyChars, 40, 1000);
		maxPlayerChars = clamp(maxPlayerChars, 20, 500);
		maxTurnsPerConversation = clamp(maxTurnsPerConversation, 1, 200);
		idleSeconds = clamp(idleSeconds, 10, 3600);
		maxDistance = Math.max(2, Math.min(64, maxDistance));
		playerCooldownSeconds = Math.max(0, Math.min(60, playerCooldownSeconds));
		playerMessagesPerHour = clamp(playerMessagesPerHour, 1, 10_000);
		globalMessagesPerHour = clamp(globalMessagesPerHour, 1, 100_000);
		maxConcurrentReplies = clamp(maxConcurrentReplies, 1, 64);
		maxConversations = clamp(maxConversations, 1, 1000);
		chatRange = Math.max(0, Math.min(128, chatRange));
		memoryChars = clamp(memoryChars, 0, 4000);
		worldSummaryEntries = clamp(worldSummaryEntries, 0, 500);
		replyTimeoutSeconds = clamp(replyTimeoutSeconds, 5, 600);
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	public JsonObject toJson() {
		return GSON.toJsonTree(this).getAsJsonObject();
	}

	/** Defaults overridden by every valid key of {@code json}. */
	public static NpcConfig fromJson(JsonObject json) {
		JsonObject merged = DEFAULTS.toJson();
		for (String key : json.keySet()) {
			JsonElement value = json.get(key);
			if (merged.has(key) && value != null && value.isJsonPrimitive()) merged.add(key, value);
		}
		try {
			return GSON.fromJson(merged, NpcConfig.class);
		} catch (RuntimeException invalid) {
			return DEFAULTS;
		}
	}

	/** Reads {@code file}, writing it with the defaults (plus any missing keys) so admins can see every limit. */
	public static NpcConfig load(Path file) {
		JsonObject json = new JsonObject();
		try {
			if (Files.isRegularFile(file)) {
				JsonElement parsed = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
				if (parsed instanceof JsonObject object) json = object;
			}
		} catch (IOException | RuntimeException unreadable) {
			return DEFAULTS;
		}
		NpcConfig config = fromJson(json);
		JsonObject written = config.toJson();
		if (!written.keySet().equals(json.keySet())) {
			try {
				Files.createDirectories(file.getParent());
				Files.writeString(file, GSON.toJson(written) + "\n", StandardCharsets.UTF_8);
			} catch (IOException ignored) {
				// The defaults still apply.
			}
		}
		return config;
	}
}
