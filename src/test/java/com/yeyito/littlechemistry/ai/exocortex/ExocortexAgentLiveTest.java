package com.yeyito.littlechemistry.ai.exocortex;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Real model turns on the local Exocortex daemon; opt in with LC_EXOCORTEX_E2E=1. */
@EnabledIfEnvironmentVariable(named = "LC_EXOCORTEX_E2E", matches = "1")
class ExocortexAgentLiveTest {
	@Test
	void answersAQuestion() throws Exception {
		String answer = ExocortexAgent.ask("Answer with one word.", "What color is redstone dust?", "low");
		assertTrue(answer.toLowerCase().contains("red"), answer);
	}

	@Test
	void runsAppToolsAndBuiltinsUntilFinished() throws Exception {
		Path workspace = Files.createTempDirectory("lc-exocortex-e2e");
		Files.writeString(workspace.resolve("secret.txt"), "copper-41\n");
		AtomicReference<String> verified = new AtomicReference<>();
		JsonObject schema = new JsonObject();
		schema.addProperty("type", "object");
		JsonObject properties = new JsonObject();
		JsonObject value = new JsonObject();
		value.addProperty("type", "string");
		properties.add("value", value);
		schema.add("properties", properties);
		JsonArray required = new JsonArray();
		required.add("value");
		schema.add("required", required);
		JsonArray tools = new JsonArray();
		tools.add(ExocortexAgent.tool("verify", "Submit the secret value.", schema, 60_000));
		ExocortexAgent agent = new ExocortexAgent(new ExocortexAgent.Options("Little Chemistry e2e",
				"You are a test agent. Read secret.txt in your working directory with your Read tool, then call verify "
						+ "with its exact trimmed contents, then stop.",
				workspace, List.of("read"), tools, ExocortexAgent.MODEL, "low", "ephemeral"),
				(name, input) -> {
					verified.set(input.get("value").getAsString());
					return ExocortexAgent.ToolOutput.ok("Verified. End your turn.");
				});
		ExocortexAgent.Result result = agent.run("Do the task.", () -> verified.get() != null,
				"You have not called verify yet; do it now.", 2);
		assertEquals("copper-41", verified.get());
		assertTrue(result.turns() >= 1);
	}
}
