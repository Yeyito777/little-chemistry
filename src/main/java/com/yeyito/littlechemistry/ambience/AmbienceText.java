package com.yeyito.littlechemistry.ambience;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.Locale;

/** Syntax checks shared by the atmosphere records; registries and content sounds are resolved by verify. */
final class AmbienceText {
	static final String ID_PATTERN = "[a-z][a-z0-9_]{0,31}";

	private AmbienceText() {
	}

	/**
	 * A sound reference: {@code "hum"} (a sound of the content that owns the atmosphere), {@code "other_content/hum"}
	 * (another content's sound), or a namespaced sound event id ({@code minecraft:ambient.cave}, {@code mymod:drone}).
	 */
	static String sound(String raw, String what) {
		if (raw == null || raw.isBlank()) {
			ValidationProblems.report(what + ": sound is empty");
			return "minecraft:ambient.cave";
		}
		String value = raw.strip();
		if (value.contains(":")) {
			String id = value.toLowerCase(Locale.ROOT);
			if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) ValidationProblems.report(what + ": invalid sound id " + raw);
			return id;
		}
		int slash = value.indexOf('/');
		if (slash >= 0) {
			if (!value.substring(0, slash).matches("[a-z0-9_]{1,64}") || !value.substring(slash + 1).matches(ID_PATTERN)) {
				ValidationProblems.report(what + ": invalid content sound " + raw + " (use content_id/sound_id)");
			}
			return value;
		}
		if (!value.matches(ID_PATTERN)) {
			ValidationProblems.report(what + ": invalid sound " + raw
					+ " (own sound id, content_id/sound_id, or a namespaced id such as minecraft:ambient.cave)");
		}
		return value;
	}

	static String id(String raw, String what) {
		if (raw == null || !raw.matches(ID_PATTERN)) {
			ValidationProblems.report(what + " id must match " + ID_PATTERN + ": " + raw);
			return "x";
		}
		return raw;
	}

	/** A block reference for conditions/placement: a block id, {@code #tag}, or {@code content:<name>}. */
	static String block(String raw, String what) {
		if (raw == null || raw.isBlank()) {
			ValidationProblems.report(what + ": block is empty");
			return "minecraft:stone";
		}
		String value = raw.strip().toLowerCase(Locale.ROOT);
		if (value.startsWith("content:")) {
			if (!value.substring(8).matches("[a-z0-9_]{1,64}")) ValidationProblems.report(what + ": invalid " + raw);
			return value;
		}
		boolean tag = value.startsWith("#");
		String id = tag ? value.substring(1) : value;
		if (!id.contains(":")) id = "minecraft:" + id;
		if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) {
			ValidationProblems.report(what + ": invalid block " + raw + " (an id, #tag, or content:<name>)");
			return "minecraft:stone";
		}
		return tag ? "#" + id : id;
	}

	static float range(float value, float min, float max, String what) {
		if (!(value >= min && value <= max)) {
			ValidationProblems.report(what + " must be " + fmt(min) + "-" + fmt(max) + " (was " + fmt(value) + ")");
			return Math.max(min, Math.min(max, Float.isFinite(value) ? value : min));
		}
		return value;
	}

	static int argb(int value) {
		return value;
	}

	static int rgb(int value, String what) {
		if (value < -1 || value > 0xFFFFFF) ValidationProblems.report(what + " must be an RGB colour 0x000000-0xFFFFFF or -1");
		return value < -1 || value > 0xFFFFFF ? -1 : value;
	}

	static String fmt(float value) {
		if (value == Math.rint(value)) return Integer.toString((int) value);
		return new java.math.BigDecimal(String.format(Locale.ROOT, "%.3g", value)).stripTrailingZeros().toPlainString();
	}
}
