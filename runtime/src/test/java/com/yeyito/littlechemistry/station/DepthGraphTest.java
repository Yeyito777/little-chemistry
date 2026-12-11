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

	@Test
	void matchesRelaxationOnRandomGraphs() {
		java.util.Random random = new java.util.Random(7);
		for (int round = 0; round < 300; round++) {
			int size = 2 + random.nextInt(30);
			java.util.List<String> keys = new java.util.ArrayList<>();
			for (int i = 0; i < size; i++) keys.add("g:" + i);
			java.util.List<String> vanilla = List.of("m:dirt", "m:diamond", "m:sand");
			java.util.List<DepthGraph.Edge> edges = new java.util.ArrayList<>();
			int count = random.nextInt(size * 2 + 1);
			for (int e = 0; e < count; e++) {
				String output = random.nextInt(10) == 0 ? "m:coal" : keys.get(random.nextInt(size));
				java.util.List<String> inputs = new java.util.ArrayList<>();
				int width = 1 + random.nextInt(4);
				for (int i = 0; i < width; i++) {
					int pick = random.nextInt(size + vanilla.size() + 1);
					inputs.add(pick < size ? keys.get(pick) : pick < size + vanilla.size() ? vanilla.get(pick - size) : "g:stray");
				}
				edges.add(new DepthGraph.Edge(output, inputs));
			}
			java.util.Set<String> generated = new java.util.HashSet<>(keys);
			generated.add("g:stray");
			java.util.function.ToIntFunction<String> base = key -> key.equals("m:diamond") ? 2 : 0;
			assertEquals(relax(edges, keys, generated, base, 1),
					DepthGraph.compute(edges, keys, generated::contains, base, 1), "round " + round);
		}
	}

	/** The plain relaxation the graph used first: the reference answer. */
	private static Map<String, Integer> relax(List<DepthGraph.Edge> edges, List<String> generatedKeys, Set<String> generated,
			java.util.function.ToIntFunction<String> baseline, int withoutRecipe) {
		Map<String, Integer> depth = new java.util.HashMap<>();
		Set<String> hasRecipe = new java.util.HashSet<>();
		for (DepthGraph.Edge edge : edges) if (generated.contains(edge.output())) hasRecipe.add(edge.output());
		for (String key : generatedKeys) if (!hasRecipe.contains(key)) depth.put(key, withoutRecipe);
		boolean changed = true;
		while (changed) {
			changed = false;
			for (DepthGraph.Edge edge : edges) {
				if (!generated.contains(edge.output())) continue;
				int deepest = 0;
				boolean known = true;
				for (String input : edge.inputs()) {
					if (input.equals(edge.output())) {
						known = false;
						break;
					}
					int value;
					if (generated.contains(input)) {
						Integer computed = depth.get(input);
						if (computed == null) {
							if (hasRecipe.contains(input)) {
								known = false;
								break;
							}
							value = withoutRecipe;
						} else {
							value = computed;
						}
					} else {
						value = baseline.applyAsInt(input);
					}
					deepest = Math.max(deepest, value);
				}
				if (!known) continue;
				Integer current = depth.get(edge.output());
				if (current == null || deepest + 1 < current) {
					depth.put(edge.output(), deepest + 1);
					changed = true;
				}
			}
		}
		for (String key : hasRecipe) depth.putIfAbsent(key, withoutRecipe);
		return depth;
	}
}
