package com.yeyito.littlechemistry.ai.generation;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Fits engine reference text to a host's capabilities, so a capability the host does not offer is never mentioned to
 * its jobs (not just refused by {@code verify}).
 *
 * <ul>
 *   <li>Contract prose marks a mention of an optional contract as {@code [[quests.md: text]]}: the text stays when the
 *   host offers that contract and goes otherwise (with its line, when it filled whole lines). A host that offers
 *   everything sees the text with the markers removed, exactly as before.</li>
 *   <li>API signature digests ({@link ApiDigest}) drop the types and members of a capability the host does not offer,
 *   matched by that capability's source marker in {@link CapabilityMap} (e.g. {@code DynamicNpcSpec},
 *   {@code startQuest(}).</li>
 * </ul>
 */
final class HostText {
	private static final Pattern MARK = Pattern.compile("\\[\\[([a-z0-9-]+\\.md): (.*?)]]", Pattern.DOTALL);
	/** The second line of every {@link ApiDigest} digest: signatures follow it until the text ends. */
	private static final String DIGEST_HEAD = "Generated from the running classes;";
	private static final Pattern TYPE_LINE = Pattern.compile("^(record|class|interface|enum) (\\w+)");

	/** Runtime classes that only serve one optional contract: a host without it does not see them in the class index. */
	private static final java.util.Map<String, List<String>> CLASSES = java.util.Map.of(
			"npc.md", List.of("com.yeyito.littlechemistry.npc.", "com.yeyito.littlechemistry.client.npc.",
					"com.yeyito.littlechemistry.ai.generation.NpcContract", "com.yeyito.littlechemistry.ai.preview.NpcPreview",
					"com.yeyito.littlechemistry.network.NpcChat"),
			"quests.md", List.of("com.yeyito.littlechemistry.progression.DynamicQuest",
					"com.yeyito.littlechemistry.progression.PersonalQuest", "com.yeyito.littlechemistry.progression.client.Quest",
					"com.yeyito.littlechemistry.ai.generation.QuestsContract", "com.yeyito.littlechemistry.network.QuestState",
					"com.yeyito.littlechemistry.network.PersonalQuests"),
			"modifiers.md", List.of("com.yeyito.littlechemistry.modifier.", "com.yeyito.littlechemistry.behavior.ModifierBehavior",
					"com.yeyito.littlechemistry.ai.generation.ModifiersContract",
					"com.yeyito.littlechemistry.ai.preview.ModifierPreview"));

	private HostText() {
	}

	/** Whether a runtime class only serves an optional contract the host does not offer. */
	static boolean hiddenClass(String binaryName, Predicate<String> offered) {
		for (var entry : CLASSES.entrySet()) {
			if (offered.test(entry.getKey())) continue;
			for (String prefix : entry.getValue()) if (binaryName.startsWith(prefix)) return true;
		}
		return false;
	}

	/** Whether a class is hidden from some host (so {@code class_source} checks the job's own index first). */
	static boolean hideable(String binaryName) {
		return hiddenClass(binaryName, contract -> false);
	}

	/** {@code reference/classes/INDEX.txt} ({@code <owner>\t<binary name>} lines) without the host's hidden classes. */
	static String classIndex(String index, Predicate<String> offered) {
		StringBuilder out = new StringBuilder(index.length());
		for (String line : index.split("(?<=\n)")) {
			int tab = line.indexOf('\t');
			if (tab >= 0 && hiddenClass(line.substring(tab + 1).strip(), offered)) continue;
			out.append(line);
		}
		return out.toString();
	}

	/** Contract text for a host: markers resolved, and any signature digest in it filtered. */
	static String render(String text, Predicate<String> offered) {
		String resolved = resolveMarkers(text, offered);
		int digest = resolved.indexOf(DIGEST_HEAD);
		if (digest < 0) return resolved;
		return resolved.substring(0, digest) + signatures(resolved.substring(digest), offered);
	}

	/** Every marker's text when offered, else nothing (and the rest of its line break when it filled whole lines). */
	static String resolveMarkers(String text, Predicate<String> offered) {
		Matcher matcher = MARK.matcher(text);
		StringBuilder out = new StringBuilder(text.length());
		int last = 0;
		while (matcher.find()) {
			out.append(text, last, matcher.start());
			last = matcher.end();
			if (offered.test(matcher.group(1))) {
				out.append(matcher.group(2));
				continue;
			}
			boolean lineStart = matcher.start() == 0 || text.charAt(matcher.start() - 1) == '\n';
			if (lineStart && last < text.length() && text.charAt(last) == '\n') last++;
		}
		return out.append(text, last, text.length()).toString();
	}

	/** A signature digest without the types and members of capabilities the host does not offer. */
	static String signatures(String digest, Predicate<String> offered) {
		List<Pattern> hidden = new ArrayList<>();
		for (CapabilityMap.Capability capability : CapabilityMap.capabilities()) {
			if (!offered.test(capability.contract())) hidden.add(capability.used());
		}
		if (hidden.isEmpty()) return digest;
		StringBuilder out = new StringBuilder(digest.length());
		boolean skippingType = false;
		for (String line : digest.split("\n", -1)) {
			Matcher type = TYPE_LINE.matcher(line);
			if (type.find()) {
				skippingType = matches(hidden, type.group(2)) || matches(hidden, type.group(1) + " " + type.group(2) + "(");
				if (skippingType) continue;
				line = withoutComponents(line, hidden);
			} else if (skippingType) {
				if (line.equals("}")) skippingType = false;
				continue;
			} else if (line.startsWith("  ") && matches(hidden, line)) {
				continue;
			}
			out.append(line).append('\n');
		}
		out.setLength(Math.max(0, out.length() - 1));
		return out.toString();
	}

	private static boolean matches(List<Pattern> hidden, String text) {
		for (Pattern pattern : hidden) if (pattern.matcher(text).find()) return true;
		return false;
	}

	/** A record header without the components a hidden capability owns ({@code List<DynamicQuest> quests}). */
	private static String withoutComponents(String line, List<Pattern> hidden) {
		int open = line.indexOf('(');
		int close = line.lastIndexOf(')');
		if (!line.startsWith("record ") || open < 0 || close < open) return line;
		List<String> kept = new ArrayList<>();
		int depth = 0;
		int start = open + 1;
		for (int index = open + 1; index <= close; index++) {
			char c = line.charAt(index);
			if (c == '<') depth++;
			else if (c == '>') depth--;
			else if ((c == ',' && depth == 0) || index == close) {
				String component = line.substring(start, index).trim();
				if (!component.isEmpty() && !matches(hidden, component)) kept.add(component);
				start = index + 1;
			}
		}
		return line.substring(0, open + 1) + String.join(", ", kept) + line.substring(close);
	}
}
