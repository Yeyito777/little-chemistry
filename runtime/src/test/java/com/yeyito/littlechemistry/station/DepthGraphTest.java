package com.yeyito.littlechemistry.station;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DepthGraphTest {
	private static final Set<String> GENERATED = Set.of("g:a", "g:b", "g:c", "g:d", "g:loose", "g:x", "g:y");

	private static Map<String, Integer> compute(List<DepthGraph.Edge> edges) {
		return DepthGraph.compute(edges, GENERATED, GENERATED::contains, key -> key.equals("m:diamond") ? 2 : 0, 1);
	}

	private static DepthGraph.Edge edge(String output, String... inputs) {
		return new DepthGraph.Edge(output, List.of(inputs));
	}

	@Test
	void chainsAddOnePerCraft() {
		Map<String, Integer> depth = compute(List.of(edge("g:a", "m:iron", "m:coal"), edge("g:b", "g:a", "m:stick"),
				edge("g:c", "g:b", "g:a")));
		assertEquals(1, depth.get("g:a"));
		assertEquals(2, depth.get("g:b"));
		assertEquals(3, depth.get("g:c"));
	}

	@Test
	void cheapestRecipeWinsRegardlessOfOrder() {
		Map<String, Integer> depth = compute(List.of(edge("g:c", "g:b"), edge("g:b", "g:a"), edge("g:a", "m:dirt"),
				edge("g:c", "m:dirt")));
		assertEquals(1, depth.get("g:c"));
		assertEquals(2, depth.get("g:b"));
	}

	@Test
	void hostBaselineCountsForVanillaInputs() {
		assertEquals(3, compute(List.of(edge("g:a", "m:diamond"))).get("g:a"));
	}

	@Test
	void contentWithoutRecipeHasTheDefaultAndCyclesTerminate() {
		Map<String, Integer> depth = compute(List.of(edge("g:x", "g:y"), edge("g:y", "g:x"), edge("g:d", "g:loose")));
		assertEquals(1, depth.get("g:loose"));
		assertEquals(2, depth.get("g:d"));
		assertEquals(1, depth.get("g:x"));
		assertEquals(1, depth.get("g:y"));
	}

	@Test
	void cycleWithAnExitTakesTheExit() {
		Map<String, Integer> depth = compute(List.of(edge("g:x", "g:y"), edge("g:y", "g:x"), edge("g:y", "m:sand")));
		assertEquals(1, depth.get("g:y"));
		assertEquals(2, depth.get("g:x"));
	}

	@Test
	void vanillaOutputsAreNotGivenDepth() {
		Map<String, Integer> depth = compute(List.of(edge("m:coal", "g:a"), edge("g:a", "m:dirt")));
		assertEquals(null, depth.get("m:coal"));
	}
}
