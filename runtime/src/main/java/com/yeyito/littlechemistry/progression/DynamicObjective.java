package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.ValidationProblems;

/**
 * Something a player does, counted by the engine: the trigger of an advancement or one objective of a quest.
 *
 * <ul>
 * <li>{@code obtain(item, n)}: has n of the item in the inventory at once (counted on every inventory change).</li>
 * <li>{@code craft(item, n)}: takes n crafted results from any crafting grid, furnace, or workstation output.</li>
 * <li>{@code kill(entity, n)}: kills n of the entity ({@code self}/{@code content:<name>} for an invented creature,
 * {@code #minecraft:undead} for a tag).</li>
 * <li>{@code use(item, n)}: right-clicks with the item n times.</li>
 * <li>{@code place(block, n)}: places n of the block.</li>
 * <li>{@code visitStructure(id)} / {@code visitBiome(id or #tag)} / {@code visitDimension(id)}: stands inside it.</li>
 * <li>{@code trade(item, n)}: completes n villager or wandering-trader trades whose result or cost is the item
 * ({@code "any"} for every trade).</li>
 * <li>{@code custom(id, n)}: only behavior code advances it, with {@code Progression.progress(player, "<id>", n)}.</li>
 * </ul>
 * Items accept {@code self}, {@code content:<name>}, a vanilla item id, or an item {@code #tag}.
 */
public record DynamicObjective(DynamicObjectiveKind kind, String target, int count, String label) {
	public static final int MAX_COUNT = 10_000;

	public DynamicObjective {
		if (kind == null) {
			ValidationProblems.report("Objective kind is missing");
			kind = DynamicObjectiveKind.CUSTOM;
		}
		target = target == null ? "" : target.strip();
		switch (kind) {
			case VISIT -> {
				int colon = target.indexOf(':');
				String scope = colon < 0 ? "" : target.substring(0, colon);
				if (!scope.equals("structure") && !scope.equals("biome") && !scope.equals("dimension")) {
					ValidationProblems.report("Visit target '" + target + "' must be structure:<id>, biome:<id or #tag>, or dimension:<id>");
				} else {
					ProgressionText.reference(target.substring(colon + 1), "Visit " + scope, scope.equals("biome"));
				}
				count = 1;
			}
			case CUSTOM -> ProgressionText.id(target, "Custom objective");
			case TRADE -> {
				if (!target.equals("any")) ProgressionText.reference(target, "Trade item", true);
			}
			default -> ProgressionText.reference(target, kind.name().toLowerCase(java.util.Locale.ROOT) + " target", true);
		}
		ProgressionText.range(count, 1, MAX_COUNT, "Objective count");
		label = ProgressionText.optional(label, "Objective label", 60);
	}

	public static DynamicObjective obtain(String item, int count) {
		return new DynamicObjective(DynamicObjectiveKind.OBTAIN, item, count, "");
	}

	public static DynamicObjective craft(String item, int count) {
		return new DynamicObjective(DynamicObjectiveKind.CRAFT, item, count, "");
	}

	public static DynamicObjective kill(String entity, int count) {
		return new DynamicObjective(DynamicObjectiveKind.KILL, entity, count, "");
	}

	public static DynamicObjective use(String item, int count) {
		return new DynamicObjective(DynamicObjectiveKind.USE, item, count, "");
	}

	public static DynamicObjective place(String block, int count) {
		return new DynamicObjective(DynamicObjectiveKind.PLACE, block, count, "");
	}

	public static DynamicObjective visitStructure(String structure) {
		return new DynamicObjective(DynamicObjectiveKind.VISIT, "structure:" + structure, 1, "");
	}

	public static DynamicObjective visitBiome(String biome) {
		return new DynamicObjective(DynamicObjectiveKind.VISIT, "biome:" + biome, 1, "");
	}

	public static DynamicObjective visitDimension(String dimension) {
		return new DynamicObjective(DynamicObjectiveKind.VISIT, "dimension:" + dimension, 1, "");
	}

	public static DynamicObjective trade(String item, int count) {
		return new DynamicObjective(DynamicObjectiveKind.TRADE, item, count, "");
	}

	public static DynamicObjective custom(String id, int count) {
		return new DynamicObjective(DynamicObjectiveKind.CUSTOM, id, count, "");
	}

	/** The line shown in the quest log (default: generated from the kind, target, and count). */
	public DynamicObjective withLabel(String text) {
		return new DynamicObjective(kind, target, count, text);
	}

	/** The visit scope ({@code structure}, {@code biome}, {@code dimension}) or empty for other kinds. */
	public String visitScope() {
		if (kind != DynamicObjectiveKind.VISIT) return "";
		return target.substring(0, Math.max(0, target.indexOf(':')));
	}

	/** The visit target without its scope prefix. */
	public String visitTarget() {
		return kind == DynamicObjectiveKind.VISIT ? target.substring(target.indexOf(':') + 1) : target;
	}
}
