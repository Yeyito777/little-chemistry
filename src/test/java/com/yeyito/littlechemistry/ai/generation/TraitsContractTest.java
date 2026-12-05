package com.yeyito.littlechemistry.ai.generation;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

final class TraitsContractTest {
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
}
