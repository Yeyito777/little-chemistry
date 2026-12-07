package com.yeyito.littlechemistry.ai.exocortex;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A job conversation may write only its workspace; the engine's inputs stay read-only and there is no network. */
final class JobSandboxTest {
	@Test
	void jobSandboxKeepsInputsReadOnlyHidesSecretsAndHasNoNetwork() {
		JsonObject sandbox = ExocortexAgent.jobSandbox();
		assertEquals(List.of("reference", "existing", ".existing-sourcepath", "request.json"),
				strings(sandbox.getAsJsonArray("readOnly")));
		assertTrue(strings(sandbox.getAsJsonArray("hidden"))
				.contains(Path.of(System.getProperty("user.home"), ".ssh").toString()));
		assertFalse(sandbox.get("network").getAsBoolean());
		assertFalse(sandbox.has("writable"), "only the job workspace is writable");
	}

	private static List<String> strings(JsonArray array) {
		return array.asList().stream().map(JsonElement::getAsString).toList();
	}
}
