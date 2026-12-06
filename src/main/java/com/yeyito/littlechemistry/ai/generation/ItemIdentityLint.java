package com.yeyito.littlechemistry.ai.generation;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Warns about stack comparisons that only look at the item: every generated item of one kind shares a carrier item, so
 * {@code a.getItem() == b.getItem()} and {@code a.is(b.getItem())} are true for ANY two inventions of that kind (a
 * filter set to scoria also takes pumice). These are warnings, not failures: the comparison is right for vanilla-only
 * stacks.
 */
final class ItemIdentityLint {
	private static final int MAX_WARNINGS = 6;
	private static final String RECEIVER = "[\\w$]+(?:\\s*\\([^()\\n]*\\))?(?:\\s*\\.\\s*[\\w$]+(?:\\s*\\([^()\\n]*\\))?)*";
	/** {@code x.getItem() == y.getItem()}, {@code !=}, and {@code x.getItem().equals(y.getItem())}. */
	private static final Pattern ITEM_EQUALITY = Pattern.compile(
			"(" + RECEIVER + ")\\s*\\.\\s*getItem\\(\\)\\s*(?:[!=]=\\s*|\\.\\s*equals\\(\\s*)(" + RECEIVER
					+ ")\\s*\\.\\s*getItem\\(\\)");
	/** {@code x.is(y.getItem())}: an ItemStack tested against another stack's (carrier) item. */
	private static final Pattern IS_OTHER_ITEM = Pattern.compile(
			"(" + RECEIVER + ")\\s*\\.\\s*is\\(\\s*(" + RECEIVER + ")\\s*\\.\\s*getItem\\(\\)\\s*\\)");

	private ItemIdentityLint() {
	}

	static List<String> warnings(String source) {
		if (source == null || source.isEmpty()) return List.of();
		String code = blankCommentsAndStrings(source);
		List<Finding> findings = new ArrayList<>();
		scan(code, ITEM_EQUALITY, findings);
		scan(code, IS_OTHER_ITEM, findings);
		findings.sort(java.util.Comparator.comparingInt(Finding::line));
		List<String> warnings = new ArrayList<>();
		for (Finding finding : findings) {
			if (warnings.size() == MAX_WARNINGS) break;
			warnings.add("Line " + finding.line() + ": `" + finding.snippet() + "` compares only the carrier item, so it "
					+ "matches every invention of that kind; compare stacks with `DynamicContentObjects.sameItem(a, b)` "
					+ "(or `ItemStack.isSameItem`, which respects invention identity).");
		}
		return List.copyOf(warnings);
	}

	private static void scan(String code, Pattern pattern, List<Finding> findings) {
		Matcher matcher = pattern.matcher(code);
		while (matcher.find()) {
			String receiver = matcher.group(1).strip();
			// Live.is(ItemStack) takes the stack itself, not its item.
			if (receiver.equals("live") || receiver.startsWith("Live.of")) continue;
			int line = 1;
			for (int index = 0; index < matcher.start(); index++) if (code.charAt(index) == '\n') line++;
			findings.add(new Finding(line, matcher.group().replaceAll("\\s+", " ")));
		}
	}

	private record Finding(int line, String snippet) {
	}

	/** Blanks comments and string contents but keeps line breaks, so line numbers stay true. */
	private static String blankCommentsAndStrings(String source) {
		StringBuilder out = new StringBuilder(source.length());
		int length = source.length();
		int index = 0;
		while (index < length) {
			char c = source.charAt(index);
			if (source.startsWith("//", index)) {
				while (index < length && source.charAt(index) != '\n') index++;
			} else if (source.startsWith("/*", index) || source.startsWith("\"\"\"", index)) {
				String close = c == '/' ? "*/" : "\"\"\"";
				int end = source.indexOf(close, index + 2 + (c == '/' ? 0 : 1));
				end = end < 0 ? length : end + close.length();
				for (int at = index; at < end; at++) if (source.charAt(at) == '\n') out.append('\n');
				out.append(' ');
				index = end;
			} else if (c == '"' || c == '\'') {
				index++;
				while (index < length && source.charAt(index) != c && source.charAt(index) != '\n') {
					if (source.charAt(index) == '\\') index++;
					index++;
				}
				if (index < length && source.charAt(index) == c) index++;
				out.append(' ');
			} else {
				out.append(c);
				index++;
			}
		}
		return out.toString();
	}
}
