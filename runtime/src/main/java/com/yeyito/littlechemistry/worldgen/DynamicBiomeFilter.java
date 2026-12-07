package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.ArrayList;
import java.util.List;

/**
 * Where a natural occurrence may appear: dimensions plus an optional biome allow-list and deny-list.
 *
 * @param dimensions {@code overworld}, {@code the_nether}, {@code the_end} (or a full dimension id); {@code *} means any
 * @param biomes     biome ids ({@code minecraft:plains}) or biome tags ({@code #minecraft:is_forest}); empty = every
 *                   biome of those dimensions
 * @param excluded   biome ids or tags never used, even when {@code biomes} matches
 */
public record DynamicBiomeFilter(List<String> dimensions, List<String> biomes, List<String> excluded) {
	public static final int MAX_ENTRIES = 16;

	public DynamicBiomeFilter {
		dimensions = normalize(dimensions, "dimension", false);
		biomes = normalize(biomes, "biome", true);
		excluded = normalize(excluded, "excluded biome", true);
		if (dimensions.isEmpty()) dimensions = List.of("minecraft:overworld");
	}

	public static DynamicBiomeFilter overworld() {
		return new DynamicBiomeFilter(List.of("overworld"), List.of(), List.of());
	}

	public static DynamicBiomeFilter nether() {
		return new DynamicBiomeFilter(List.of("the_nether"), List.of(), List.of());
	}

	public static DynamicBiomeFilter end() {
		return new DynamicBiomeFilter(List.of("the_end"), List.of(), List.of());
	}

	/** One dimension by id, e.g. an invented realm's {@code little_chemistry:<result id>}. */
	public static DynamicBiomeFilter dimension(String id) {
		return new DynamicBiomeFilter(List.of(id), List.of(), List.of());
	}

	/** Every dimension and biome. */
	public static DynamicBiomeFilter anywhere() {
		return new DynamicBiomeFilter(List.of("*"), List.of(), List.of());
	}

	/** Only these biome ids or #tags (in this filter's dimensions). */
	public DynamicBiomeFilter withBiomes(String... value) {
		return new DynamicBiomeFilter(dimensions, List.of(value), excluded);
	}

	/** Never these biome ids or #tags. */
	public DynamicBiomeFilter without(String... value) {
		return new DynamicBiomeFilter(dimensions, biomes, List.of(value));
	}

	public boolean anyDimension() {
		return dimensions.contains("*");
	}

	private static List<String> normalize(List<String> values, String what, boolean tags) {
		if (values == null) return List.of();
		List<String> result = new ArrayList<>();
		for (String raw : values) {
			if (raw == null || raw.isBlank()) continue;
			String value = raw.strip().toLowerCase(java.util.Locale.ROOT);
			boolean tag = value.startsWith("#");
			String id = tag ? value.substring(1) : value;
			if (value.equals("*") && what.equals("dimension")) {
				result.add("*");
				continue;
			}
			if (tag && !tags) {
				ValidationProblems.report("A " + what + " cannot be a tag: " + raw);
				continue;
			}
			if (!id.contains(":")) id = "minecraft:" + id;
			if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
				ValidationProblems.report("Invalid " + what + " id: " + raw);
				continue;
			}
			result.add(tag ? "#" + id : id);
		}
		if (result.size() > MAX_ENTRIES) ValidationProblems.report("A biome filter lists at most " + MAX_ENTRIES + " " + what + "s");
		return List.copyOf(result);
	}
}
