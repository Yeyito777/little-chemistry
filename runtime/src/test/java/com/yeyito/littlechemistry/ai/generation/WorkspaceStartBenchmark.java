package com.yeyito.littlechemistry.ai.generation;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Job start time on a real world's sources: LC_WORKSPACE_BENCH=<generation-workspace copy> (it gets a .jobs dir).
 * Opens and closes jobs one after another, as a busy server does between catalog changes.
 */
@EnabledIfEnvironmentVariable(named = "LC_WORKSPACE_BENCH", matches = ".+")
final class WorkspaceStartBenchmark {
	@Test
	void jobStart() throws Exception {
		Path world = Path.of(System.getenv("LC_WORKSPACE_BENCH"));
		GenerationRequest request = GenerationRequest.recipe(new JsonObject(), null, null);
		// The reference tree is prepared once per world per process; keep it out of the per-job numbers.
		GenerationWorkspace.open(world, request).close();
		List<Long> opens = new ArrayList<>();
		List<Long> closes = new ArrayList<>();
		for (int job = 0; job < 8; job++) {
			if (job == 4) {
				// A catalog change between jobs: one invention's files are rewritten.
				Path changed = world.resolve("items").resolve("bench_new_item");
				Files.createDirectories(changed);
				Files.writeString(changed.resolve("definition.json"), "{\"bench\":" + System.nanoTime() + "}");
			}
			long start = System.nanoTime();
			GenerationWorkspace workspace = GenerationWorkspace.open(world, request);
			opens.add((System.nanoTime() - start) / 1_000_000);
			start = System.nanoTime();
			workspace.close();
			closes.add((System.nanoTime() - start) / 1_000_000);
		}
		System.out.println("BENCH open ms " + opens + " close ms " + closes);
	}
}
