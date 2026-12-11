package com.yeyito.littlechemistry.modifier;

import java.util.List;

/** {@code existing/MODIFIERS.md}: every modifier the world knows (hosts' and invented), for generation workspaces. */
public final class ModifierWorkspace {
	public static final String FILE = "MODIFIERS.md";

	private ModifierWorkspace() {
	}

	/** The document for the current registry; never throws. */
	public static String document() {
		try {
			return render(ModifierRegistry.all());
		} catch (RuntimeException | LinkageError error) {
			return "# Modifiers in this world\n\nSee `reference/contracts/modifiers.md`.\n";
		}
	}

	private static String does(DynamicModifierSpec spec) {
		String text = String.join("; ", spec.lines()).replace("|", "/");
		return text.isEmpty() ? "nothing (cosmetic)" : text;
	}

	static String render(List<ModifierRegistry.Known> known) {
		StringBuilder text = new StringBuilder("""
				# Modifiers in this world

				Named modifiers any mob, player, or item can carry (`reference/contracts/modifiers.md`). Use these ids with
				`Modifiers.apply(...)` and in rules; define a new one only for a twist none of these has.

				| id | name | polarity | targets | from | what it does |
				|---|---|---|---|---|---|
				""");
		for (ModifierRegistry.Known entry : known) {
			DynamicModifierSpec spec = entry.spec();
			StringBuilder targets = new StringBuilder();
			for (ModifierTarget target : spec.targets()) {
				if (!targets.isEmpty()) targets.append(", ");
				targets.append(target.serializedName());
			}
			String from = entry.owner() != null ? "`" + entry.owner().name() + "`"
					: entry.host() == null ? "built-in" : entry.host() + " (hand-made)";
			text.append("| `").append(spec.id()).append("` | ").append(spec.name()).append(" | ")
					.append(spec.polarity().serializedName()).append(" | ").append(targets).append(" | ")
					.append(from).append(" | ").append(does(spec)).append(" |\n");
		}
		if (known.isEmpty()) text.append("| (none yet) | | | | | |\n");
		return text.toString();
	}
}
