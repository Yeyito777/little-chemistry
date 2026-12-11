package com.yeyito.littlechemistry.modifier;

import java.util.Map;

/** Typed reads of a condition's or action's arguments, falling back to its type's defaults. */
public record RuleArgs(RuleVocabulary.Type type, Map<String, String> values) {
	public String text(String name) {
		String value = values.get(name);
		if (value != null) return value;
		RuleVocabulary.Arg arg = type.arg(name);
		return arg == null || arg.fallback() == null ? "" : arg.fallback();
	}

	public double number(String name) {
		String value = text(name);
		return value.isEmpty() ? 0 : Double.parseDouble(value);
	}

	public int integer(String name) {
		return (int) Math.round(number(name));
	}

	public boolean bool(String name) {
		return Boolean.parseBoolean(text(name));
	}

	public boolean has(String name) {
		return values.containsKey(name);
	}
}
