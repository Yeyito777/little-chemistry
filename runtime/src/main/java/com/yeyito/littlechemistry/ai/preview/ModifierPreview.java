package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicAlchemy;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import com.yeyito.littlechemistry.modifier.DynamicModifierSpec;
import com.yeyito.littlechemistry.modifier.ModifierPolarity;
import com.yeyito.littlechemistry.modifier.ModifierTarget;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Invented modifiers as players meet them: the prefixed nameplate over a mob, the prefixed item name with its tooltip
 * lines, the outline colour; plus {@code modifiers.md}, the exact plain-English reading of every rule (modifiers and
 * effect rules), so the model can check that what it wrote does what it meant.
 */
final class ModifierPreview {
	private static final int CELL_WIDTH = 900;
	private static final int LINE = 16;

	private ModifierPreview() {
	}

	static void write(DynamicAlchemy alchemy, Path directory, List<ContentPreview.Sheet> sheets) throws IOException {
		if (alchemy == null) return;
		boolean effectRules = alchemy.effects().stream().anyMatch(effect -> !effect.rules().isEmpty());
		if (alchemy.modifiers().isEmpty() && !effectRules) return;
		if (!alchemy.modifiers().isEmpty()) {
			List<PreviewImage> cells = new ArrayList<>();
			for (DynamicModifierSpec modifier : alchemy.modifiers()) cells.add(cell(modifier));
			PreviewImage.grid(cells, 1).writePng(directory.resolve("modifiers.png"));
			sheets.add(new ContentPreview.Sheet("modifiers.png", "each invented modifier as players see it: the "
					+ "prefixed nameplate over a mob, the prefixed item name and tooltip lines (polarity colour), its "
					+ "outline colour, and its facts (targets, stacking, group, weight, rarity, lifetime)"));
		}
		Files.writeString(directory.resolve("modifiers.md"), document(alchemy), StandardCharsets.UTF_8);
		sheets.add(new ContentPreview.Sheet("modifiers.md", "the exact plain-English reading of every stat and rule "
				+ "of each modifier and effect, as the engine will run it; check it says what you meant"));
	}

	static String document(DynamicAlchemy alchemy) {
		StringBuilder text = new StringBuilder("# Modifiers and effect rules as the engine reads them\n\n");
		for (DynamicModifierSpec modifier : alchemy.modifiers()) {
			text.append("## ").append(modifier.id()).append(" - ").append(modifier.name()).append(" (")
					.append(modifier.polarity().serializedName()).append(")\n");
			text.append("- targets: ").append(targets(modifier))
					.append(!modifier.itemTarget() ? "" : modifier.scope() == null ? "; acts where its item kind is used "
							+ "(weapons held, armor worn, other items carried)" : "; acts when " + modifier.scope().serializedName())
					.append("; stacks up to ").append(modifier.maxStacks())
					.append(modifier.group().isEmpty() ? "" : "; group " + modifier.group())
					.append("; weight ").append(modifier.weight()).append("; rarity ")
					.append(modifier.rarity() >= 0 ? "+" : "").append(modifier.rarity())
					.append(modifier.lifetime() > 0 ? "; lasts " + modifier.lifetime() + " s" : "; permanent")
					.append(modifier.tags().isEmpty() ? "" : "; tags " + String.join(", ", modifier.tags())).append('\n');
			if (!modifier.description().isEmpty()) text.append("- tooltip: ").append(modifier.description()).append('\n');
			rules(text, modifier.rules().summary());
			text.append('\n');
		}
		for (DynamicEffectSpec effect : alchemy.effects()) {
			if (effect.rules().isEmpty()) continue;
			text.append("## effect ").append(effect.id()).append(" - ").append(effect.displayName())
					.append(" (stacks = amplifier + 1)\n");
			rules(text, effect.rules().summary());
			text.append('\n');
		}
		return text.toString();
	}

	private static void rules(StringBuilder text, List<String> summary) {
		if (summary.isEmpty()) {
			text.append("- does nothing (cosmetic)\n");
			return;
		}
		for (String line : summary) text.append("- ").append(line).append('\n');
	}

	private static String targets(DynamicModifierSpec modifier) {
		List<String> names = new ArrayList<>();
		for (ModifierTarget target : modifier.targets()) names.add(target.serializedName());
		return String.join(", ", names);
	}

	private static PreviewImage cell(DynamicModifierSpec modifier) {
		List<String> lines = modifier.lines();
		int height = 150 + Math.max(lines.size(), 1) * LINE;
		PreviewImage cell = new PreviewImage(CELL_WIDTH, height, PreviewImage.BACKGROUND);
		cell.label("MODIFIER " + modifier.id() + " (" + modifier.polarity().serializedName().toUpperCase(Locale.ROOT)
				+ ")", 6, 6);
		String prefix = modifier.name() + " ";
		// Nameplate: vanilla's translucent black box with the coloured prefix and white name.
		String mob = modifier.entityTarget() ? "Zombie" : null;
		int y = 30;
		if (mob != null) {
			String plate = prefix + mob;
			int width = PreviewImage.textWidth(plate) + 12;
			cell.fill(8, y, width, PreviewImage.labelHeight() + 8, 0x3A3A3A);
			cell.text(prefix, 14, y + 4, 0xFF000000 | modifier.color());
			cell.text(mob, 14 + PreviewImage.textWidth(prefix), y + 4, 0xFFFFFFFF);
			// Outline swatch: the mob silhouette rim in the modifier's colour.
			int ox = width + 30;
			cell.fill(ox, y - 4, 26, 40, modifier.color());
			cell.fill(ox + 3, y - 1, 20, 34, 0x4E7A3A);
			cell.label("OUTLINE", ox + 34, y + 10);
			y += 54;
		}
		// Tooltip: dark purple-rimmed panel; name line, then the modifier's own lines in polarity colour.
		String item = modifier.itemTarget() ? itemFor(modifier) : null;
		String nameLine = item == null ? null : prefix + item;
		List<String> shown = new ArrayList<>();
		shown.add(modifier.name() + (modifier.lifetime() > 0 ? " (" + modifier.lifetime() + "S)" : ""));
		shown.addAll(lines);
		int panelWidth = Math.min(CELL_WIDTH - 16, 12 + shown.stream()
				.mapToInt(PreviewImage::textWidth).max().orElse(100)
				+ (nameLine == null ? 0 : 0));
		if (nameLine != null) panelWidth = Math.max(panelWidth, PreviewImage.textWidth(nameLine) + 12);
		int rows = shown.size() + (nameLine == null ? 0 : 1);
		cell.fill(8, y, panelWidth, rows * LINE + 10, 0x25033F);
		cell.fill(10, y + 2, panelWidth - 4, rows * LINE + 6, 0x100010);
		int ty = y + 6;
		if (nameLine != null) {
			cell.text(prefix, 14, ty, 0xFF000000 | modifier.color());
			cell.text(item, 14 + PreviewImage.textWidth(prefix), ty, 0xFFFFFFFF);
			ty += LINE;
		}
		int polarity = polarity(modifier.polarity());
		for (int index = 0; index < shown.size(); index++) {
			cell.text(shown.get(index), 14, ty, index == 0 ? 0xFF000000 | modifier.color() : polarity);
			ty += LINE;
		}
		y = ty + 14;
		cell.fill(8, y, 28, 12, modifier.color());
		cell.label(String.format(Locale.ROOT, "COLOUR %06X  TARGETS %s  STACKS %d%s  WEIGHT %d  RARITY %+d", modifier.color(),
				targets(modifier).toUpperCase(Locale.ROOT), modifier.maxStacks(),
				modifier.group().isEmpty() ? "" : "  GROUP " + modifier.group().toUpperCase(Locale.ROOT),
				modifier.weight(), modifier.rarity()), 42, y + 2);
		return cell;
	}

	private static String itemFor(DynamicModifierSpec modifier) {
		for (ModifierTarget target : modifier.targets()) {
			switch (target) {
				case MELEE -> {
					return "Iron Sword";
				}
				case RANGED -> {
					return "Bow";
				}
				case ARMOR -> {
					return "Iron Chestplate";
				}
				case TOOL -> {
					return "Iron Pickaxe";
				}
				case CONSUMABLE -> {
					return "Golden Apple";
				}
				case ITEM -> {
					return "Compass";
				}
				default -> {
				}
			}
		}
		return "Item";
	}

	private static int polarity(ModifierPolarity polarity) {
		return switch (polarity) {
			case BUFF -> 0xFF55FF55;
			case CURSE -> 0xFFFF5555;
			case QUIRK -> 0xFFFFAA00;
		};
	}
}
