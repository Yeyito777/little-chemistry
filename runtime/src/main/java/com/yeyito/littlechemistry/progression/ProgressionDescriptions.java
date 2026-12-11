package com.yeyito.littlechemistry.progression;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Player-facing and AI-facing text for progression data (quest log lines, existing-content summaries). */
public final class ProgressionDescriptions {
	private ProgressionDescriptions() {
	}

	/** The quest-log line of an objective: its label, or one made from kind, count, and target. */
	public static String objective(DynamicObjective objective, String owner) {
		if (!objective.label().isEmpty()) return objective.label();
		String name = ProgressionRefs.displayName(objective.target(), owner);
		int count = objective.count();
		return switch (objective.kind()) {
			case OBTAIN -> "Collect " + count + " " + name;
			case CRAFT -> "Craft " + count + " " + name;
			case KILL -> "Defeat " + count + " " + name;
			case USE -> count == 1 ? "Use " + name : "Use " + name + " " + count + " times";
			case PLACE -> "Place " + count + " " + name;
			case VISIT -> "Visit " + readable(objective.visitTarget()) + switch (objective.visitScope()) {
				case "biome" -> " (biome)";
				case "dimension" -> " (dimension)";
				default -> "";
			};
			case TRADE -> objective.target().equals("any") ? "Make " + count + (count == 1 ? " trade" : " trades")
					: "Trade for " + name + (count == 1 ? "" : " x" + count);
			case CUSTOM -> readable(objective.target()) + (count == 1 ? "" : " (" + count + ")");
		};
	}

	static String readable(String id) {
		String path = id.startsWith("#") ? id.substring(1) : id;
		path = path.substring(path.indexOf(':') + 1);
		path = path.substring(path.lastIndexOf('/') + 1).replace('_', ' ');
		return path.isEmpty() ? id : Character.toUpperCase(path.charAt(0)) + path.substring(1);
	}

	/** Compact lines describing everything a spec adds, for other jobs reading existing content. */
	public static List<String> summary(DynamicProgressionSpec spec, String owner) {
		List<String> lines = new ArrayList<>();
		if (spec.profession() != null) {
			lines.add("profession \"" + spec.profession().name() + "\" (job site " + spec.profession().workstation()
					+ "; other inventions add trades with profession content:" + owner + ")");
		}
		for (DynamicTrade trade : spec.trades()) {
			lines.add("trade " + trade.profession() + " L" + trade.level() + ": " + trade.costCount() + " " + trade.cost()
					+ (trade.costB().isEmpty() ? "" : " + " + trade.costBCount() + " " + trade.costB())
					+ " -> " + trade.resultCount() + " " + trade.result());
		}
		for (DynamicLoot loot : spec.loot()) {
			lines.add("loot " + loot.table() + ": " + loot.min() + "-" + loot.max() + " " + loot.item()
					+ (loot.weight() > 0 ? " weight " + loot.weight() : " chance " + loot.chance()));
		}
		for (DynamicAdvancement advancement : spec.advancements()) {
			lines.add("advancement " + owner + "/" + advancement.id() + " \"" + advancement.title() + "\" "
					+ advancement.frame().name().toLowerCase(Locale.ROOT)
					+ (advancement.tab() ? " (own tab)" : " under " + advancement.parent())
					+ (advancement.trigger() == null ? " (granted by code)" : " when " + objective(advancement.trigger(), owner)));
		}
		boolean quests = com.yeyito.littlechemistry.host.LcRuntime.offers(com.yeyito.littlechemistry.host.Capability.QUESTS);
		for (DynamicQuest quest : quests ? spec.quests() : List.<DynamicQuest>of()) {
			lines.add("quest " + owner + "/" + quest.id() + " \"" + quest.title() + "\" starts "
					+ quest.start().name().toLowerCase(Locale.ROOT)
					+ (quest.requires().isEmpty() ? "" : " after " + String.join(", ", quest.requires())));
		}
		return lines;
	}
}
