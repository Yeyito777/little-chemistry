package com.yeyito.littlechemistry.station;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Crafting depth over a recipe graph, as pure arithmetic over item keys. A key that is not generated has its baseline
 * (vanilla: 0); a generated key is one more than the deepest input of its cheapest recipe; a generated key no recipe
 * makes (or only a cycle makes) has {@code withoutRecipe}. The answer does not depend on recipe order and cycles
 * cannot loop.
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
		int fallback = clamp(withoutRecipe);
		Set<String> hasRecipe = new HashSet<>();
		for (Edge edge : edges) if (isGenerated.test(edge.output())) hasRecipe.add(edge.output());

		// Knuth's generalisation of Dijkstra: a recipe fires once all its made-by-recipe inputs are final, and the
		// smallest pending depth is final when popped. Same least fixed point as relaxing until stable, in O(E log V).
		Map<String, List<Pending>> waitingOn = new HashMap<>();
		PriorityQueue<Candidate> queue = new PriorityQueue<>(Comparator.comparingInt(Candidate::depth));
		for (Edge edge : edges) {
			String output = edge.output();
			if (!isGenerated.test(output)) continue;
			int deepest = 0;
			Set<String> waiting = new HashSet<>();
			boolean selfLoop = false;
			for (String input : edge.inputs()) {
				if (input.equals(output)) {
					selfLoop = true;
					break;
				}
				if (isGenerated.test(input)) {
					if (hasRecipe.contains(input)) waiting.add(input);
					else deepest = Math.max(deepest, fallback);
				} else {
					deepest = Math.max(deepest, base.applyAsInt(input));
				}
			}
			if (selfLoop) continue;
			if (waiting.isEmpty()) {
				queue.add(new Candidate(output, clamp(deepest + 1)));
				continue;
			}
			Pending pending = new Pending(output, deepest, waiting.size());
			for (String input : waiting) waitingOn.computeIfAbsent(input, ignored -> new ArrayList<>()).add(pending);
		}
		Map<String, Integer> depth = new HashMap<>();
		while (!queue.isEmpty()) {
			Candidate next = queue.poll();
			if (depth.containsKey(next.key())) continue;
			depth.put(next.key(), next.depth());
			for (Pending pending : waitingOn.getOrDefault(next.key(), List.of())) {
				pending.deepest = Math.max(pending.deepest, next.depth());
				if (--pending.remaining == 0 && !depth.containsKey(pending.output)) {
					queue.add(new Candidate(pending.output, clamp(pending.deepest + 1)));
				}
			}
		}
		for (String key : generatedKeys) if (!hasRecipe.contains(key)) depth.putIfAbsent(key, fallback);
		// Made only through cycles: as if no recipe made it.
		for (String key : hasRecipe) depth.putIfAbsent(key, fallback);
		return depth;
	}

	private record Candidate(String key, int depth) {
	}

	private static final class Pending {
		final String output;
		int deepest;
		int remaining;

		Pending(String output, int deepest, int remaining) {
			this.output = output;
			this.deepest = deepest;
			this.remaining = remaining;
		}
	}

	private static int clamp(int value) {
		return Math.max(0, Math.min(MAX_DEPTH, value));
	}
}
