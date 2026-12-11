package com.yeyito.littlechemistry.station;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Crafting depth over a recipe graph, as pure arithmetic over item keys. A key that is not generated has its baseline
 * (vanilla: 0); a generated key is one more than the deepest input of its cheapest recipe; a generated key no recipe
 * makes (or only a cycle makes) has {@code withoutRecipe}. Relaxation runs until nothing changes, so the answer does
 * not depend on recipe order and cycles cannot loop.
 */
public final class DepthGraph {
	/** Depth is clamped here so a pathological chain cannot overflow anything that multiplies it. */
	public static final int MAX_DEPTH = 1_000;

	public record Edge(String output, List<String> inputs) {
		public Edge {
			inputs = List.copyOf(inputs);
		}
	}

	private DepthGraph() {
	}

	/** The depth of every generated key that appears as a recipe output or is listed in {@code generatedKeys}. */
	public static Map<String, Integer> compute(List<Edge> edges, Iterable<String> generatedKeys,
			Predicate<String> generated, ToIntFunction<String> baseline, int withoutRecipe) {
		// Each key is classified once (the predicates may look up catalogs or parse ids).
		Map<String, Boolean> generatedCache = new HashMap<>();
		Map<String, Integer> baselineCache = new HashMap<>();
		Predicate<String> isGenerated = key -> generatedCache.computeIfAbsent(key, generated::test);
		ToIntFunction<String> base = key -> baselineCache.computeIfAbsent(key, k -> Math.max(0, baseline.applyAsInt(k)));
		Map<String, Integer> depth = new HashMap<>();
		Map<String, Boolean> hasRecipe = new HashMap<>();
		for (Edge edge : edges) if (isGenerated.test(edge.output())) hasRecipe.put(edge.output(), true);
		for (String key : generatedKeys) if (!hasRecipe.containsKey(key)) depth.put(key, clamp(withoutRecipe));
		int rounds = hasRecipe.size() + 2;
		boolean changed = true;
		while (changed && rounds-- > 0) {
			changed = false;
			for (Edge edge : edges) {
				String output = edge.output();
				if (!isGenerated.test(output)) continue;
				int deepest = 0;
				boolean known = true;
				for (String input : edge.inputs()) {
					if (input.equals(output)) {
						known = false;
						break;
					}
					int value;
					if (isGenerated.test(input)) {
						Integer computed = depth.get(input);
						if (computed == null) {
							if (hasRecipe.containsKey(input)) {
								known = false;
								break;
							}
							value = clamp(withoutRecipe);
						} else {
							value = computed;
						}
					} else {
						value = base.applyAsInt(input);
					}
					deepest = Math.max(deepest, value);
				}
				if (!known) continue;
				int candidate = clamp(deepest + 1);
				Integer current = depth.get(output);
				if (current == null || candidate < current) {
					depth.put(output, candidate);
					changed = true;
				}
			}
		}
		for (String key : hasRecipe.keySet()) depth.putIfAbsent(key, clamp(withoutRecipe));
		return depth;
	}

	private static int clamp(int value) {
		return Math.max(0, Math.min(MAX_DEPTH, value));
	}
}
