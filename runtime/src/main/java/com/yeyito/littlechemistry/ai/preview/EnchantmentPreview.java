package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.content.DynamicEnchantmentSpec;
import com.yeyito.littlechemistry.content.GeneratedContentSpec;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

/**
 * Preview of a generated enchantment: the tome with its glint, the tooltips it produces, and which enchanting-table
 * levels can roll each of its levels (the vanilla cost formula).
 */
public final class EnchantmentPreview {
	private static final int TOOLTIP_BACKGROUND = 0xFF100010;
	private static final int TOOLTIP_BORDER = 0xFF2A0060;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int RED = 0xFFFF5555;
	private static final int WHITE = 0xFFFFFFFF;
	private static final int AQUA = 0xFF55FFFF;
	private static final int[] TABLE_LEVELS = {1, 5, 10, 15, 20, 25, 30};
	private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

	private EnchantmentPreview() {
	}

	static List<ContentPreview.Sheet> write(GeneratedContentSpec content, Path directory) throws IOException {
		DynamicEnchantmentSpec spec = content.enchantment();
		List<ContentPreview.Sheet> sheets = new ArrayList<>();
		PreviewImage tome = tome(content);
		tome.writePng(directory.resolve("enchantment-tome.png"));
		sheets.add(new ContentPreview.Sheet("enchantment-tome.png", "the tome icon enlarged with the enchantment glint "
				+ "(purple bands; the game animates them), and at inventory size on a slot"));
		tooltips(spec).writePng(directory.resolve("enchantment-tooltips.png"));
		sheets.add(new ContentPreview.Sheet("enchantment-tooltips.png", "tooltip lines as the game shows them: the "
				+ "tome's stored enchantment, then an item carrying every level I-" + roman(spec.maxLevel())
				+ (spec.curse() ? " (red: a curse)" : " (gray)")));
		List<String> lines = rollTable(spec);
		table(spec, lines).writePng(directory.resolve("enchantment-table.png"));
		sheets.add(new ContentPreview.Sheet("enchantment-table.png", "where it is found and which enchanting-table "
				+ "option levels can roll each level: " + String.join("; ", lines)));
		return sheets;
	}

	/** Vanilla-formula summary: for each table option level, the levels this enchantment can roll on a book and on iron. */
	static List<String> rollTable(DynamicEnchantmentSpec spec) {
		List<String> lines = new ArrayList<>();
		if (!spec.enchantingTable() || spec.treasure()) {
			lines.add("never offered by the enchanting table (" + (spec.treasure() ? "treasure" : "table off") + ")");
			return lines;
		}
		for (int tableLevel : TABLE_LEVELS) {
			TreeSet<Integer> book = rollable(spec, tableLevel, 1);
			TreeSet<Integer> iron = rollable(spec, tableLevel, 14);
			lines.add("table " + tableLevel + ": book " + levels(book) + ", iron tool " + levels(iron));
		}
		return lines;
	}

	/**
	 * Levels the vanilla selection can produce for one table option: power = option + 1 + two rolls of 0..E/4, scaled by
	 * up to +-15%; at each power the highest level whose cost window contains it is the candidate.
	 */
	static TreeSet<Integer> rollable(DynamicEnchantmentSpec spec, int tableLevel, int enchantability) {
		int low = tableLevel + 1;
		int high = tableLevel + 1 + 2 * (enchantability / 4);
		int minPower = Math.max(1, Math.round(low * 0.85F));
		int maxPower = Math.round(high * 1.15F);
		TreeSet<Integer> levels = new TreeSet<>();
		for (int power = minPower; power <= maxPower; power++) {
			for (int level = spec.maxLevel(); level >= 1; level--) {
				if (power >= spec.minCost(level) && power <= spec.maxCost(level)) {
					levels.add(level);
					break;
				}
			}
		}
		return levels;
	}

	private static String levels(TreeSet<Integer> levels) {
		if (levels.isEmpty()) return "none";
		List<String> names = new ArrayList<>();
		for (int level : levels) names.add(roman(level));
		return String.join("/", names);
	}

	static String roman(int level) {
		return level >= 1 && level <= ROMAN.length ? ROMAN[level - 1] : Integer.toString(level);
	}

	private static PreviewImage tome(GeneratedContentSpec content) {
		PreviewTexture icon = ContentPreviewMeshes.texture("tome", content.texture());
		PreviewTexture glinted = glint(icon);
		int texel = 16;
		PreviewImage cell = new PreviewImage(16 * texel + 200, 16 * texel + 40, PreviewImage.BACKGROUND);
		cell.texture(glinted, 8, 32, 16 * texel / glinted.width(), true);
		cell.label("tome with glint", 6, 6);
		int slotX = 16 * texel + 40;
		cell.fill(slotX, 40, 3 * 18 + 8, 3 * 18 + 8, 0xFF8B8B8B);
		ArtPreview.fit(cell, glinted, slotX + 4, 44, 48);
		cell.label("in slot", slotX, 120);
		return cell;
	}

	/** Purple diagonal glint bands over opaque texels, like the item glint's colour and slant. */
	static PreviewTexture glint(PreviewTexture icon) {
		int[] pixels = icon.argb().clone();
		for (int y = 0; y < icon.height(); y++) for (int x = 0; x < icon.width(); x++) {
			int index = y * icon.width() + x;
			int argb = pixels[index];
			int alpha = argb >>> 24;
			if (alpha == 0) continue;
			int strength = ((x + y) % 7 < 2) ? 130 : 45;
			int blended = PreviewImage.blend(argb | 0xFF000000, 0xFFA060FF, strength);
			pixels[index] = (alpha << 24) | (blended & 0xFFFFFF);
		}
		return new PreviewTexture(icon.id() + "_glint", icon.width(), icon.height(), pixels);
	}

	private static PreviewImage tooltips(DynamicEnchantmentSpec spec) {
		int color = spec.curse() ? RED : GRAY;
		String name = spec.name().toUpperCase(Locale.ROOT);
		List<Line> tome = new ArrayList<>();
		tome.add(new Line("(TOME)", AQUA));
		tome.add(new Line(fullName(name, spec.bookLevel(), spec.maxLevel()), color));
		List<Line> item = new ArrayList<>();
		item.add(new Line("(ENCHANTED ITEM)", WHITE));
		for (int level = 1; level <= spec.maxLevel(); level++) item.add(new Line(fullName(name, level, spec.maxLevel()), color));
		PreviewImage first = tooltip(tome);
		PreviewImage second = tooltip(item);
		PreviewImage sheet = new PreviewImage(first.width() + second.width() + 60,
				Math.max(first.height(), second.height()) + 50, PreviewImage.BACKGROUND);
		sheet.label("tooltips", 6, 6);
		sheet.blit(first, 20, 34);
		sheet.blit(second, first.width() + 40, 34);
		return sheet;
	}

	/** Vanilla omits the level only for single-level enchantments at level I. */
	static String fullName(String name, int level, int maxLevel) {
		return level == 1 && maxLevel == 1 ? name : name + " " + roman(level);
	}

	private record Line(String text, int rgb) {
	}

	private static PreviewImage tooltip(List<Line> lines) {
		int width = 24;
		for (Line line : lines) width = Math.max(width, PreviewImage.textWidth(line.text()) + 24);
		int height = lines.size() * 18 + 16;
		PreviewImage box = new PreviewImage(width, height, TOOLTIP_BACKGROUND);
		box.fill(0, 0, width, 2, TOOLTIP_BORDER);
		box.fill(0, height - 2, width, 2, TOOLTIP_BORDER);
		box.fill(0, 0, 2, height, TOOLTIP_BORDER);
		box.fill(width - 2, 0, 2, height, TOOLTIP_BORDER);
		for (int index = 0; index < lines.size(); index++) {
			box.text(lines.get(index).text(), 10, 9 + index * 18, lines.get(index).rgb());
		}
		return box;
	}

	private static PreviewImage table(DynamicEnchantmentSpec spec, List<String> rolls) {
		List<String> lines = new ArrayList<>();
		lines.add(spec.name().toUpperCase(Locale.ROOT) + "  MAX " + roman(spec.maxLevel()) + "  WEIGHT " + spec.weight()
				+ " (" + rarity(spec.weight()) + ")  ANVIL " + spec.anvilCost());
		lines.add("SLOTS: " + String.join(" ", spec.slots()).toUpperCase(Locale.ROOT));
		lines.add("ITEMS: " + String.join(" ", spec.supportedItems()).toUpperCase(Locale.ROOT));
		if (!spec.primaryItems().isEmpty()) lines.add("TABLE ITEMS: " + String.join(" ", spec.primaryItems()).toUpperCase(Locale.ROOT));
		List<String> found = new ArrayList<>();
		if (spec.enchantingTable() && !spec.treasure()) found.add("TABLE");
		if (spec.tradeable()) found.add("LIBRARIANS");
		if (spec.randomLoot()) found.add("LOOT");
		found.add("TOME");
		lines.add("FOUND: " + String.join(" ", found) + (spec.treasure() ? "  TREASURE" : "") + (spec.curse() ? "  CURSE" : ""));
		if (!spec.exclusiveWith().isEmpty()) lines.add("EXCLUSIVE: " + String.join(" ", spec.exclusiveWith()).toUpperCase(Locale.ROOT));
		for (int level = 1; level <= spec.maxLevel(); level++) {
			lines.add("LEVEL " + roman(level) + " POWER " + spec.minCost(level) + "-" + spec.maxCost(level));
		}
		for (String roll : rolls) lines.add(roll.toUpperCase(Locale.ROOT));
		int width = 0;
		for (String line : lines) width = Math.max(width, PreviewImage.textWidth(line));
		PreviewImage image = new PreviewImage(Math.min(2400, width + 40), lines.size() * 18 + 30, 0xFF202020);
		for (int index = 0; index < lines.size(); index++) image.text(lines.get(index), 16, 14 + index * 18, WHITE);
		return image;
	}

	private static String rarity(int weight) {
		if (weight >= 10) return "COMMON";
		if (weight >= 5) return "UNCOMMON";
		if (weight >= 2) return "RARE";
		return "VERY RARE";
	}
}
