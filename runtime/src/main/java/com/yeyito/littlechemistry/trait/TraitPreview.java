package com.yeyito.littlechemistry.trait;

import com.yeyito.littlechemistry.ai.preview.PreviewImage;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * {@code preview/traits.png}: the traits a result will have (declared, implied, coined) as its tooltip shows them,
 * plus a report of which existing inventions already react to or share them and what verify would reject.
 */
public final class TraitPreview {
	private static final int BACKGROUND = 0xFF100010;
	private static final int BORDER = 0xFF2A0060;
	private static final int TRAIT = 0xFF55FFFF;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int GOLD = 0xFFFFAA00;

	private TraitPreview() {
	}

	/** The sheet's file name and what it shows (with the report), or null when the result has no traits. */
	public static String[] write(GeneratedContentSpec content, Path directory) throws IOException {
		DynamicTraitSet declared = TraitVerification.declared(content.components());
		DynamicTraitSet implied = DynamicTraits.implied(content.item(), content.block(), content.fluid(),
				content.enchantment() != null);
		Set<String> mentioned = TraitVerification.mentionedTraits(content.behaviorSource());
		if (declared.isEmpty() && implied.isEmpty() && mentioned.isEmpty()) return null;
		DynamicTraitSet effective = implied.merge(new DynamicTraitSet(declared.values(), List.of()));
		List<String> lines = new ArrayList<>();
		for (Map.Entry<String, String> entry : effective.values().entrySet()) lines.add(tooltipLine(entry.getKey(), entry.getValue()));
		PreviewImage tooltip = tooltip(lines);
		tooltip.writePng(directory.resolve("traits.png"));

		StringBuilder report = new StringBuilder("tooltip trait line(s) as players see them. Report: ");
		report.append("declared {").append(declared).append("}");
		if (!implied.isEmpty()) report.append("; implied by native properties {").append(implied).append("}");
		for (DynamicTraitDefinition coined : declared.coined()) {
			report.append("; coins '").append(coined.name()).append("' (").append(coined.type().serializedName())
					.append("): ").append(coined.description());
		}
		if (!mentioned.isEmpty()) report.append("; behavior asks about or gives ").append(mentioned);
		Map<String, Set<String>> reactors = reactors(effective.values().keySet());
		if (!reactors.isEmpty()) {
			report.append("; existing inventions whose behavior reacts to these traits: ");
			List<String> parts = new ArrayList<>();
			reactors.forEach((trait, names) -> parts.add(trait + " -> " + String.join(", ", names)));
			report.append(String.join("; ", parts));
		}
		List<String> sharing = new ArrayList<>();
		for (String trait : effective.values().keySet()) {
			List<String> holders = DynamicTraitRegistry.holders(trait);
			if (!holders.isEmpty()) sharing.add(trait + " also on " + String.join(", ", holders.stream().limit(8).toList()));
		}
		if (!sharing.isEmpty()) report.append("; shared with ").append(String.join("; ", sharing));
		Set<String> matchable = new TreeSet<>();
		for (String trait : mentioned) {
			List<String> holders = DynamicTraitRegistry.holders(trait);
			matchable.add(trait + ": " + (holders.isEmpty() ? "vanilla defaults only" : String.join(", ",
					holders.stream().limit(8).toList()) + " + vanilla defaults"));
		}
		if (!matchable.isEmpty()) report.append("; things your behavior will find: ").append(String.join("; ", matchable));
		List<String> problems = TraitVerification.problems(content);
		report.append(problems.isEmpty() ? "; verify: traits OK" : "; verify would reject: " + String.join(" | ", problems));
		return new String[] {"traits.png", report.toString()};
	}

	private static Map<String, Set<String>> reactors(Set<String> traits) {
		Map<String, Set<String>> reactors = new TreeMap<>();
		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
			for (String trait : TraitVerification.mentionedTraits(definition.behaviorSource())) {
				if (traits.contains(trait)) reactors.computeIfAbsent(trait, ignored -> new TreeSet<>()).add(definition.name());
			}
		}
		return reactors;
	}

	static String tooltipLine(String trait, String value) {
		String name = trait.replace('_', ' ');
		return value.isEmpty() ? name : name + " " + value;
	}

	private static PreviewImage tooltip(List<String> lines) {
		List<String> shown = new ArrayList<>();
		shown.add("TRAITS");
		for (String line : lines) shown.add(line.toUpperCase(Locale.ROOT));
		int width = 24;
		for (String line : shown) width = Math.max(width, PreviewImage.textWidth(line) + 24);
		int height = shown.size() * 18 + 16;
		PreviewImage box = new PreviewImage(width, height, BACKGROUND);
		box.fill(0, 0, width, 2, BORDER);
		box.fill(0, height - 2, width, 2, BORDER);
		box.fill(0, 0, 2, height, BORDER);
		box.fill(width - 2, 0, 2, height, BORDER);
		for (int index = 0; index < shown.size(); index++) {
			box.text(shown.get(index), 10, 9 + index * 18, index == 0 ? GOLD : index > 0 ? TRAIT : GRAY);
		}
		return box;
	}
}
