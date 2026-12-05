package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.Locale;

/** Syntax normalization of the references a dimension spec carries; registries are checked by verify. */
final class RealmText {
	private RealmText() {
	}

	/**
	 * A block reference: {@code self}, {@code content:<generated name>}, or a block id with optional state properties
	 * ({@code minecraft:basalt[axis=y]}).
	 */
	static String block(String raw, String what) {
		if (raw == null || raw.isBlank()) {
			ValidationProblems.report(what + " is empty");
			return "minecraft:stone";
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
			ValidationProblems.report("Invalid block in " + what + ": " + raw
					+ " (use self, content:<name>, or an id such as minecraft:basalt[axis=y])");
			return "minecraft:stone";
		}
		return id + properties;
	}

	/** An item, entity, particle, or sound reference: {@code self}, {@code content:<name>}, or a namespaced id. */
	static String id(String raw, String what, boolean allowContent) {
		if (raw == null || raw.isBlank()) {
			ValidationProblems.report(what + " is empty");
			return "";
		}
		String value = raw.strip();
		if (allowContent && value.equals("self")) return value;
		if (value.startsWith("content:")) {
			if (!allowContent) {
				ValidationProblems.report(what + " must be a vanilla id: " + raw);
				return "";
			}
			if (!value.substring("content:".length()).matches("[a-z0-9_]{1,64}")) {
				ValidationProblems.report("Invalid generated content name in " + what + ": " + raw);
			}
			return value;
		}
		String id = value.toLowerCase(Locale.ROOT);
		if (!id.contains(":")) id = "minecraft:" + id;
		if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
			ValidationProblems.report("Invalid id in " + what + ": " + raw);
			return "";
		}
		return id;
	}

	static int rgb(int color, String what) {
		if (color < 0 || color > 0xFFFFFF) ValidationProblems.report(what + " must be an RGB colour 0x000000-0xFFFFFF");
		return color & 0xFFFFFF;
	}

	static String hex(int rgb) {
		return String.format(Locale.ROOT, "#%06x", rgb & 0xFFFFFF);
	}
}
