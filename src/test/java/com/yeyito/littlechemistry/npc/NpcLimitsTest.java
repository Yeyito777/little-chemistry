package com.yeyito.littlechemistry.npc;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NpcLimitsTest {
	private static NpcConfig config(int perHour, int global, int concurrent) {
		JsonObject json = new JsonObject();
		json.addProperty("playerMessagesPerHour", perHour);
		json.addProperty("globalMessagesPerHour", global);
		json.addProperty("maxConcurrentReplies", concurrent);
		json.addProperty("playerCooldownSeconds", 2);
		return NpcConfig.fromJson(json);
	}

	@Test
	void cooldownHourlyGlobalAndConcurrency() {
		NpcLimits limits = new NpcLimits();
		UUID alex = UUID.randomUUID();
		UUID sam = UUID.randomUUID();
		NpcConfig config = config(3, 4, 2);
		assertNull(limits.tryAcquire(alex, 0, config));
		assertNotNull(limits.tryAcquire(alex, 1_000, config), "cooldown");
		assertNull(limits.tryAcquire(sam, 1_000, config));
		assertNotNull(limits.tryAcquire(alex, 3_000, config), "two replies running");
		limits.release();
		limits.release();
		assertNull(limits.tryAcquire(alex, 3_000, config));
		limits.release();
		assertNull(limits.tryAcquire(alex, 6_000, config));
		limits.release();
		String hourly = limits.tryAcquire(alex, 9_000, config);
		assertTrue(hourly.contains("this hour"));
		assertTrue(limits.tryAcquire(sam, 9_000, config).contains("Everyone"));
		assertNull(limits.tryAcquire(alex, 3_600_001, config), "the oldest message left the window");
	}

	@Test
	void configDefaultsOverridesAndClamps(@TempDir Path directory) throws Exception {
		assertEquals("claude-haiku-5-5", NpcConfig.DEFAULTS.model());
		assertEquals("never", NpcConfig.DEFAULTS.credits());
		JsonObject json = new JsonObject();
		json.addProperty("model", "claude-sonnet-5-5");
		json.addProperty("maxReplyChars", 5);
		json.addProperty("credits", "maybe");
		json.addProperty("unknown", 3);
		NpcConfig config = NpcConfig.fromJson(json);
		assertEquals("claude-sonnet-5-5", config.model());
		assertEquals(40, config.maxReplyChars());
		assertEquals("never", config.credits());
		assertEquals(NpcConfig.DEFAULTS.idleSeconds(), config.idleSeconds());

		Path file = directory.resolve("npcs.json");
		Files.writeString(file, "{\"idleSeconds\": 30}");
		assertEquals(30, NpcConfig.load(file).idleSeconds());
		JsonObject written = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
		assertEquals(30, written.get("idleSeconds").getAsInt());
		assertTrue(written.has("globalMessagesPerHour"), "missing keys are written with defaults");
		Files.writeString(file, "not json");
		assertEquals(NpcConfig.DEFAULTS, NpcConfig.load(file));
	}

	@Test
	void memoryKeepsNotesAndResetsDailyCounters(@TempDir Path directory) {
		Path file = directory.resolve("npc-memory.json");
		NpcMemoryStore store = new NpcMemoryStore(file);
		UUID alex = UUID.randomUUID();
		UUID sam = UUID.randomUUID();
		store.entry("smith", alex, 5).gifts.put("minecraft:bread", 2);
		store.setNotes("smith", alex, "Alex owes me coal.", 5, 100);
		store.setNotes("oracle", sam, "Asked about fate.", 5, 100);
		store.save();
		NpcMemoryStore loaded = new NpcMemoryStore(file);
		assertEquals("Alex owes me coal.", loaded.notes("smith", alex));
		assertEquals("", loaded.notes("smith", sam), "one player's notes never reach another");
		assertEquals(2, loaded.entry("smith", alex, 5).gifts.get("minecraft:bread"));
		assertFalse(loaded.entry("smith", alex, 6).gifts.containsKey("minecraft:bread"), "a new day resets gifts");
		assertEquals("Alex owes me coal.", loaded.notes("smith", alex), "but keeps notes");
		assertEquals(java.util.Set.of("oracle"), loaded.retainOnly(List.of("smith")));
		assertEquals("", loaded.notes("oracle", sam));
		assertEquals(1, loaded.forget(null, alex));
		assertEquals(0, loaded.size());
	}
}
