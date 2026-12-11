package com.yeyito.littlechemistry.modifier;

import java.util.Map;

/** One "when" of a rule or a conditional stat: a {@link RuleVocabulary} condition type and its arguments. */
public record RuleCondition(String type, Map<String, String> args) {
	public RuleCondition {
		if (type == null || type.isBlank()) throw new IllegalArgumentException("A condition needs a type");
		type = type.strip();
		RuleVocabulary.Type known = RuleVocabulary.condition(type);
		if (known == null) {
			throw new IllegalArgumentException("Unknown condition '" + type + "' (known: " + names() + ")");
		}
		args = Map.copyOf(RuleVocabulary.check("Condition", known, args));
	}

	/** {@code RuleCondition.of("time", "is", "night")}: type then name/value pairs. */
	public static RuleCondition of(String type, String... pairs) {
		return new RuleCondition(type, Rules.pairs(pairs));
	}

	public RuleArgs read() {
		return new RuleArgs(RuleVocabulary.condition(type), args);
	}

	public String summary() {
		return RuleVocabulary.condition(type).summary().apply(read());
	}

	private static String names() {
		StringBuilder names = new StringBuilder();
		for (RuleVocabulary.Type type : RuleVocabulary.conditions()) {
			if (!names.isEmpty()) names.append(", ");
			names.append(type.name());
		}
		return names.toString();
	}
}
