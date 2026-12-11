package com.yeyito.littlechemistry.modifier;

import java.util.Map;

/** One "then" of a rule: a {@link RuleVocabulary} action type and its arguments. */
public record RuleAction(String type, Map<String, String> args) {
	public RuleAction {
		if (type == null || type.isBlank()) throw new IllegalArgumentException("An action needs a type");
		type = type.strip();
		RuleVocabulary.Type known = RuleVocabulary.action(type);
		if (known == null) {
			throw new IllegalArgumentException("Unknown action '" + type + "' (known: " + names() + ")");
		}
		args = Map.copyOf(RuleVocabulary.check("Action", known, args));
	}

	/** {@code RuleAction.of("heal", "amount", "0.3", "of", "damage")}: type then name/value pairs. */
	public static RuleAction of(String type, String... pairs) {
		return new RuleAction(type, Rules.pairs(pairs));
	}

	public RuleArgs read() {
		return new RuleArgs(RuleVocabulary.action(type), args);
	}

	public String summary() {
		return RuleVocabulary.action(type).summary().apply(read());
	}

	private static String names() {
		StringBuilder names = new StringBuilder();
		for (RuleVocabulary.Type type : RuleVocabulary.actions()) {
			if (!names.isEmpty()) names.append(", ");
			names.append(type.name());
		}
		return names.toString();
	}
}
