package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.regex.Pattern;

/** Shared checks for progression data: ids, labels, and the item/entity/content reference strings. */
final class ProgressionText {
	static final Pattern ID = Pattern.compile("[a-z][a-z0-9_]{0,31}");
	private static final Pattern NAMESPACED = Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+");
	private static final Pattern CONTENT = Pattern.compile("content:[a-z0-9_]+");

	private ProgressionText() {
	}

	static String id(String value, String what) {
		if (value == null || !ID.matcher(value).matches()) {
			ValidationProblems.report(what + " id '" + value + "' must match [a-z][a-z0-9_]{0,31}");
			return value == null ? "" : value;
		}
		return value;
	}

	static String label(String value, String what, int max) {
		String text = value == null ? "" : value.strip();
		if (text.isEmpty()) ValidationProblems.report(what + " must not be blank");
		if (text.length() > max) ValidationProblems.report(what + " is over " + max + " characters");
		return text;
	}

	static String optional(String value, String what, int max) {
		String text = value == null ? "" : value.strip();
		if (text.length() > max) ValidationProblems.report(what + " is over " + max + " characters");
		return text;
	}

	/** {@code self}, {@code content:<name>}, or a namespaced registry id (with {@code #} for a tag when allowed). */
	static String reference(String value, String what, boolean tagAllowed) {
		String text = value == null ? "" : value.strip();
		boolean ok = text.equals("self") || CONTENT.matcher(text).matches()
				|| NAMESPACED.matcher(text).matches() && (tagAllowed || !text.startsWith("#"));
		if (!ok) {
			ValidationProblems.report(what + " '" + value + "' must be \"self\", \"content:<name>\", or a namespaced id"
					+ (tagAllowed ? " (or #tag)" : ""));
		}
		return text;
	}

	static int range(int value, int min, int max, String what) {
		if (value < min || value > max) ValidationProblems.report(what + " must be " + min + ".." + max + " (was " + value + ")");
		return value;
	}

	static float chance(float value, String what) {
		if (!(value > 0F && value <= 1F)) ValidationProblems.report(what + " must be in (0, 1] (was " + value + ")");
		return value;
	}
}
