package com.yeyito.littlechemistry.space;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class SpaceAdvancementTest {
	private static JsonObject read(String path) throws Exception {
		try (InputStream in = SpaceAdvancementTest.class.getResourceAsStream(path)) {
			assertNotNull(in, path);
			return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
		}
	}

	@Test
	void reachSpaceIsAChallengeGrantedOnlyByTheServer() throws Exception {
		JsonObject advancement = read("/data/little_chemistry/advancement/little_chemistry/reach_space.json");
		assertEquals("little_chemistry:little_chemistry/root", advancement.get("parent").getAsString());
		assertEquals("challenge", advancement.getAsJsonObject("display").get("frame").getAsString());
		JsonObject reached = advancement.getAsJsonObject("criteria").getAsJsonObject("reached");
		assertEquals("minecraft:impossible", reached.get("trigger").getAsString());
	}

	@Test
	void tabRootHasABackground() throws Exception {
		JsonObject root = read("/data/little_chemistry/advancement/little_chemistry/root.json");
		assertEquals("little_chemistry:gui/advancements/backgrounds/space",
				root.getAsJsonObject("display").get("background").getAsString());
		assertNotNull(SpaceAdvancementTest.class.getResourceAsStream(
				"/assets/little_chemistry/textures/gui/advancements/backgrounds/space.png"));
	}
}
