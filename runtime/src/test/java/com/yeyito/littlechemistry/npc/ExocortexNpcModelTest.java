package com.yeyito.littlechemistry.npc;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExocortexNpcModelTest {
	@Test
	void conversationsAreEphemeralToolLessAndSandboxed() {
		JsonObject create = ExocortexNpcModel.createCommand(NpcConfig.DEFAULTS, "Borin with Alex", "SYSTEM");
		assertEquals("ephemeral", create.get("lifetime").getAsString());
		assertEquals("claude-sonnet-5-5", create.get("model").getAsString());
		assertEquals("low", create.get("effort").getAsString());
		assertEquals("none", create.getAsJsonObject("system").get("base").getAsString());
		assertEquals("SYSTEM", create.getAsJsonObject("system").get("text").getAsString());
		assertTrue(create.getAsJsonObject("tools").getAsJsonArray("builtin").isEmpty());
		assertTrue(create.getAsJsonObject("tools").getAsJsonArray("app").isEmpty());
		assertTrue(create.get("sandbox").getAsBoolean());
		assertEquals("never", create.getAsJsonObject("route").get("credits").getAsString());
		assertEquals("error", create.getAsJsonObject("route").get("whenLimited").getAsString());
	}
}
