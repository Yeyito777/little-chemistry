package com.yeyito.littlechemistry.content;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Repairs every block model of a real catalog (LC_CATALOG: a copy of world/little-chemistry/dynamic-content.json) and,
 * with LC_CATALOG_OUT set, writes the repaired catalog there so `cube check` can compare before and after. The repair
 * must be idempotent and every repaired definition must survive an encode/decode round trip.
 */
@EnabledIfEnvironmentVariable(named = "LC_CATALOG", matches = ".+")
class LiveCatalogModelRepairTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
	}

	@Test
	void repairsTheCatalog() throws Exception {
		// Tags are not bound in a unit test (block placement supports name #minecraft:dirt): collect, don't throw.
		var outcome = ValidationProblems.collect(() -> {
			run();
			return null;
		});
		if (outcome.failure() != null) throw outcome.failure();
	}

	private static void run() throws Exception {
		DynamicContentJson.Decoded decoded = DynamicContentJson.decode(Files.readAllBytes(Path.of(System.getenv("LC_CATALOG"))));
		List<DynamicContentDefinition> repaired = new ArrayList<>();
		int definitions = 0, pairs = 0, faces = 0;
		for (DynamicContentDefinition definition : decoded.definitions()) {
			var result = DynamicBlockModelRepair.repair(definition);
			if (result.report().changed()) {
				definitions++;
				pairs += result.report().zFightPairs();
				faces += result.report().stretchedFaces();
				assertFalse(DynamicBlockModelRepair.repair(result.value()).report().changed(),
						definition.name() + " changes again on a second repair");
				System.out.println(definition.name() + ": " + result.report().zFightPairs() + " z-fighting, "
						+ result.report().stretchedFaces() + " stretched");
			}
			repaired.add(result.value());
		}
		System.out.printf("repaired definitions=%d zFightNudges=%d stretchedFaces=%d of %d%n", definitions, pairs, faces,
				decoded.definitions().size());
		byte[] encoded = DynamicContentJson.encode(decoded.serverId(), decoded.revision(), repaired);
		assertTrue(DynamicContentJson.decode(encoded).definitions().size() == repaired.size());
		String out = System.getenv("LC_CATALOG_OUT");
		if (out != null && !out.isBlank()) Files.write(Path.of(out), encoded);
	}
}
