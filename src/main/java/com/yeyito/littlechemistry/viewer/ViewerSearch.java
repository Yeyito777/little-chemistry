package com.yeyito.littlechemistry.viewer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * JEI-style ingredient search. Space-separated terms must all match: plain words match the display
 * name, {@code @mod} matches the mod id or name, {@code #text} matches tooltip text, and a leading
 * {@code -} negates a term. {@code |} separates alternative term groups.
 */
public final class ViewerSearch {
	private ViewerSearch() {
	}

	public record Entry(String name, String namespace, String modName, Supplier<String> tooltip) {
		public Entry(String name, String namespace, String modName) {
			this(name, namespace, modName, () -> "");
		}
	}

	public static Predicate<Entry> compile(String query) {
		String normalized = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
		if (normalized.isEmpty()) return entry -> true;
		List<Predicate<Entry>> alternatives = new ArrayList<>();
		for (String group : normalized.split("\\|")) {
			List<Predicate<Entry>> terms = new ArrayList<>();
			for (String token : group.trim().split("\\s+")) {
				if (token.isEmpty()) continue;
				terms.add(term(token));
			}
			if (!terms.isEmpty()) alternatives.add(entry -> terms.stream().allMatch(term -> term.test(entry)));
		}
		if (alternatives.isEmpty()) return entry -> true;
		return entry -> alternatives.stream().anyMatch(alternative -> alternative.test(entry));
	}

	public static boolean matches(String query, Entry entry) {
		return compile(query).test(entry);
	}

	private static Predicate<Entry> term(String token) {
		if (token.length() > 1 && token.charAt(0) == '-') {
			Predicate<Entry> positive = term(token.substring(1));
			return positive.negate();
		}
		if (token.charAt(0) == '@') {
			String mod = token.substring(1);
			return entry -> mod.isEmpty() || lower(entry.namespace()).startsWith(mod)
					|| lower(entry.modName()).replace(" ", "").contains(mod.replace("_", ""))
					|| lower(entry.namespace()).replace("_", "").startsWith(mod.replace("_", ""));
		}
		if (token.charAt(0) == '#') {
			String text = token.substring(1);
			return entry -> text.isEmpty() || lower(entry.tooltip().get()).contains(text);
		}
		return entry -> lower(entry.name()).contains(token);
	}

	private static String lower(String value) {
		return value == null ? "" : value.toLowerCase(Locale.ROOT);
	}
}
