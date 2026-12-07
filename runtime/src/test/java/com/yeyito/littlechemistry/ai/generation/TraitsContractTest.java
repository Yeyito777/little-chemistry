package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

final class TraitsContractTest {
	@BeforeAll
	static void bootstrap() {
		// Contracts digest game classes (registries) when the reference tree is first written.
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void contractCarriesTheApiAndIsListed() throws Exception {
		GenerationContracts.Contract contract = TraitsContract.document();
		String text = contract.content();
		Files.createDirectories(Path.of("build"));
		Files.writeString(Path.of("build/traits-contract.md"), text);
		assertTrue(text.contains("pullMagnetic"), text);
		assertTrue(text.contains("Wireless"), text);
		assertTrue(text.contains("timerFinished"), text);
		assertTrue(text.length() < 40_000, "contract length " + text.length());
		assertTrue(GenerationContracts.documents().stream().anyMatch(document -> document.path().equals(TraitsContract.PATH)));
		assertTrue(GenerationContracts.API_INDEX.contains("traits.md"));
	}

	@TempDir
	Path temporaryDirectory;

	@Test
	void jobsSeeTheTraitVocabulary() throws Exception {
		Path world = temporaryDirectory.resolve("world");
		Files.createDirectories(world.resolve("items"));
		try (GenerationWorkspace job = GenerationWorkspace.open(world, GenerationRequest.recipe(new JsonObject(), null, null))) {
			String traits = Files.readString(job.root().resolve("existing").resolve("TRAITS.md"));
			assertTrue(traits.contains("`heat_source`") && traits.contains("`magnetic`"), traits);
		}
	}
}
