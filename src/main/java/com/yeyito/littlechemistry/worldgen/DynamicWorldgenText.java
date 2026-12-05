package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Syntax normalization of the block/item references worldgen specs carry; registries are checked by verify. */
final class DynamicWorldgenText {
	private DynamicWorldgenText() {
	}

	/** Block ids (and #tags when allowed), lower-cased with the minecraft namespace filled in. */
	static List<String> blockRefs(List<String> values, String what, boolean tags) {
		List<String> result = new ArrayList<>();
		for (String raw : values) {
			if (raw == null || raw.isBlank()) continue;
			String value = raw.strip().toLowerCase(Locale.ROOT);
			boolean tag = value.startsWith("#");
			if (tag && !tags) {
				ValidationProblems.report(what + " cannot use a tag: " + raw);
				continue;
			}
			String id = tag ? value.substring(1) : value;
			if (!id.contains(":")) id = "minecraft:" + id;
			if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
				ValidationProblems.report("Invalid block reference in " + what + ": " + raw);
				continue;
			}
			result.add(tag ? "#" + id : id);
		}
		if (result.size() > 16) ValidationProblems.report(what + " lists at most 16 blocks");
		return List.copyOf(result);
	}

	/**
	 * A structure palette or loot reference: {@code self}, {@code content:<generated name>}, or a vanilla/mod id with
	 * optional block-state properties ({@code minecraft:oak_stairs[facing=east,half=top]}).
	 */
	static String contentRef(String raw, String what) {
		if (raw == null || raw.isBlank()) {
			ValidationProblems.report(what + " is empty");
			return "minecraft:air";
		}
		String value = raw.strip();
		if (value.equals("self")) return value;
		if (value.startsWith("content:")) {
			String name = value.substring("content:".length());
			if (!name.matches("[a-z0-9_]{1,64}")) ValidationProblems.report("Invalid generated content name in " + what + ": " + raw);
			return value;
		}
		int bracket = value.indexOf('[');
		String id = (bracket < 0 ? value : value.substring(0, bracket)).toLowerCase(Locale.ROOT);
		String properties = bracket < 0 ? "" : value.substring(bracket);
		if (!id.contains(":")) id = "minecraft:" + id;
		if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")
				|| !properties.isEmpty() && !properties.matches("\\[[a-z0-9_]+=[a-z0-9_]+(,[a-z0-9_]+=[a-z0-9_]+)*]")) {
			ValidationProblems.report("Invalid reference in " + what + ": " + raw
					+ " (use self, content:<name>, or an id such as minecraft:oak_stairs[facing=east])");
			return "minecraft:air";
		}
		return id + properties;
	}
}
