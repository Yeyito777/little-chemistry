package com.yeyito.littlechemistry.ai.preview;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicAlchemy;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEffectAttribute;
import com.yeyito.littlechemistry.content.DynamicEffectSpec;
import com.yeyito.littlechemistry.content.DynamicPotionEffect;
import com.yeyito.littlechemistry.content.DynamicPotionSpec;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Invented effects and potions as players see them: each icon at real size and enlarged, in the HUD's square and the
 * inventory's effect row (the frames are close approximations of vanilla's GUI sprites; the icon pixels are exact), and
 * each potion's drinkable, splash, and lingering bottles and tipped arrow filled with its exact liquid colour.
 */
public final class EffectPreview {
	private static final int CELL_WIDTH = 900;
	private static final int ICON_SCALE = 10;
	private static final int HUD_SCALE = 4;
	private static final int ROW_SCALE = 3;
	private static final int BOTTLE_SCALE = 6;
	/** 16x16 masks: '#' glass, 'c' cork, 'L' liquid, 'h' highlight, '.' clear. Shapes follow vanilla's item art. */
	private static final String[] POTION = {
			"................", "......cccc......", "......cccc......", ".......##.......", ".......##.......",
			"......#hh#......", ".....#hLLL#.....", "....#hLLLLL#....", "...#hLLLLLLL#...", "...#LLLLLLLL#...",
			"...#LLLLLLLL#...", "...#LLLLLLLL#...", "....#LLLLLL#....", ".....######.....", "................",
			"................"};
	private static final String[] SPLASH = {
			"................", ".......ccc......", ".......ccc......", "......#..#......", "......####......",
			".....#hLLL#.....", "....#hLLLLL#....", "...#hLLLLLLL#...", "..#hLLLLLLLLL#..", "..#LLLLLLLLLL#..",
			"..#LLLLLLLLLL#..", "..#LLLLLLLLLL#..", "...#LLLLLLLL#...", "....########....", "................",
			"................"};
	private static final String[] LINGERING = {
			"................", ".......cc.......", ".......cc.......", ".......##.......", ".......##.......",
			".......##.......", "......#hL#......", ".....#hLLL#.....", "....#hLLLLL#....", "....#LLLLLL#....",
			"...#LLLLLLLL#...", "...#LLLLLLLL#...", "...#LLLLLLLL#...", "....########....", "................",
			"................"};
	private static final String[] ARROW = {
			"................", "................", "...........LLL..", "..........LLLL..", ".........LLLL...",
			"........#LLL....", ".......#.L......", "......#.........", ".....#..........", "....#...........",
			"...#............", "..cc............", ".ccc............", ".cc.............", "................",
			"................"};

	private EffectPreview() {
	}

	public static PreviewImage sheet(DynamicAlchemy alchemy) {
		List<PreviewImage> cells = new ArrayList<>();
		for (DynamicEffectSpec effect : alchemy.effects()) cells.add(effectCell(effect));
		for (DynamicPotionSpec potion : alchemy.potions()) cells.add(potionCell(potion, alchemy));
		return PreviewImage.grid(cells, 1);
	}

	private static PreviewImage effectCell(DynamicEffectSpec effect) {
		int iconSize = DynamicEffectSpec.ICON_SIZE;
		PreviewImage cell = new PreviewImage(CELL_WIDTH, 300, PreviewImage.BACKGROUND);
		String category = effect.category().serializedName().toUpperCase(Locale.ROOT);
		cell.label("EFFECT " + effect.id() + " - " + effect.displayName() + " (" + category + ")", 6, 6);
		PreviewTexture icon = new PreviewTexture(effect.id(), iconSize, iconSize, effect.iconPixels());
		// Enlarged on a checkerboard.
		cell.texture(icon, 8, 28, ICON_SCALE, true);
		cell.label("ENLARGED", 8, 28 + iconSize * ICON_SCALE + 4);
		int x = 8 + iconSize * ICON_SCALE + 16;
		// Real size in a HUD square, then the HUD square enlarged.
		hudSquare(cell, x, 36, 1, icon);
		cell.label("1X", x + 30, 44);
		hudSquare(cell, x, 64, HUD_SCALE, icon);
		cell.label("HUD", x, 64 + 24 * HUD_SCALE + 4);
		// Inventory effect row.
		int rowX = x + 24 * HUD_SCALE + 16;
		inventoryRow(cell, rowX, 36, effect);
		cell.label("INVENTORY", rowX, 36 + 32 * ROW_SCALE + 4);
		// Facts.
		int textY = 36 + 32 * ROW_SCALE + 24;
		cell.fill(rowX, textY, 28, 12, effect.color());
		cell.label("COLOUR " + String.format(Locale.ROOT, "%06X", effect.color())
				+ (effect.particle() == null ? "  SWIRL" : "  PARTICLE " + effect.particle()), rowX + 34, textY + 2);
		textY += 18;
		for (DynamicEffectAttribute attribute : effect.attributes()) {
			cell.label(attribute.attribute().replace("minecraft:", "") + " " + attribute.operation() + " "
					+ number(attribute.amount()) + " PER LEVEL", rowX, textY);
			textY += 14;
		}
		if (effect.pulse() != 0) {
			cell.label((effect.pulse() > 0 ? "HEALS " : "DAMAGES ") + number(Math.abs(effect.pulse())) + " EVERY "
					+ effect.tickInterval() + " TICKS PER LEVEL" + (effect.lethal() ? " (LETHAL)" : ""), rowX, textY);
			textY += 14;
		}
		if (effect.instant()) cell.label("INSTANT", rowX, textY);
		return cell;
	}

	private static void hudSquare(PreviewImage image, int x, int y, int scale, PreviewTexture icon) {
		// Approximates hud/effect_background: a 24x24 grey square with a dark rim and a lighter bevel.
		image.fill(x, y, 24 * scale, 24 * scale, 0x1E1E1E);
		image.fill(x + scale, y + scale, 22 * scale, 22 * scale, 0x6B6B6B);
		image.fill(x + scale, y + scale, 22 * scale, scale, 0x9A9A9A);
		image.fill(x + scale, y + scale, scale, 22 * scale, 0x9A9A9A);
		image.fill(x + 2 * scale, y + 2 * scale, 20 * scale, 20 * scale, 0x585858);
		image.texture(icon, x + 3 * scale, y + 3 * scale, scale, false);
	}

	private static void inventoryRow(PreviewImage image, int x, int y, DynamicEffectSpec effect) {
		int s = ROW_SCALE;
		// Approximates container/inventory/effect_background: a 120x32 panel beside the inventory.
		image.fill(x, y, 120 * s, 32 * s, 0x000000);
		image.fill(x + s, y + s, 118 * s, 30 * s, 0xC6C6C6);
		image.fill(x + s, y + s, 118 * s, s, 0xFFFFFF);
		image.fill(x + s, y + s, s, 30 * s, 0xFFFFFF);
		image.fill(x + 2 * s, y + 30 * s, 117 * s, s, 0x555555);
		image.fill(x + 118 * s, y + 2 * s, s, 29 * s, 0x555555);
		PreviewTexture icon = new PreviewTexture(effect.id(), DynamicEffectSpec.ICON_SIZE, DynamicEffectSpec.ICON_SIZE,
				effect.iconPixels());
		image.texture(icon, x + 7 * s, y + 7 * s, s, false);
		String name = effect.displayName();
		if (name.length() > 22) name = name.substring(0, 21) + ".";
		image.label(name, x + 32 * s, y + 7 * s);
		image.label(effect.instant() ? "INSTANT" : "0:45", x + 32 * s, y + 18 * s);
	}

	private static PreviewImage potionCell(DynamicPotionSpec potion, DynamicAlchemy alchemy) {
		PreviewImage cell = new PreviewImage(CELL_WIDTH, 200, PreviewImage.BACKGROUND);
		int color = liquidColor(potion, alchemy);
		cell.label("POTION " + potion.id() + " - " + String.format(Locale.ROOT, "%06X", color)
				+ (potion.color() >= 0 ? " (OVERRIDE)" : " (BLEND OF EFFECTS)"), 6, 6);
		String[][] shapes = {POTION, SPLASH, LINGERING, ARROW};
		String[] names = {"POTION OF", "SPLASH", "LINGERING", "ARROW OF"};
		for (int index = 0; index < shapes.length; index++) {
			int x = 8 + index * (16 * BOTTLE_SCALE + 24);
			cell.texture(bottle(shapes[index], color), x, 26, BOTTLE_SCALE, true);
			cell.label(names[index], x, 26 + 16 * BOTTLE_SCALE + 4);
		}
		int textX = 8 + 4 * (16 * BOTTLE_SCALE + 24);
		int textY = 30;
		cell.label(potion.displayName(), textX, textY);
		textY += 16;
		for (DynamicPotionEffect effect : potion.effects()) {
			String level = effect.amplifier() == 0 ? "" : " " + (effect.amplifier() + 1);
			cell.label(effect.effect().replace("little_chemistry:", "") + level + " " + effect.durationTicks() / 20 / 60
					+ ":" + String.format(Locale.ROOT, "%02d", effect.durationTicks() / 20 % 60), textX, textY);
			textY += 14;
		}
		for (var recipe : potion.recipes()) {
			cell.label(recipe.base().replace("minecraft:", "") + " + " + recipe.reagent().replace("minecraft:", ""),
					textX, textY);
			textY += 14;
		}
		if (potion.recipes().isEmpty()) cell.label("NO BREWING RECIPE", textX, textY);
		return cell;
	}

	private static PreviewTexture bottle(String[] mask, int liquid) {
		int[] argb = new int[256];
		for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
			argb[y * 16 + x] = switch (mask[y].charAt(x)) {
				case '#' -> 0xFFD8E4EC;
				case 'c' -> 0xFF8B5A2B;
				case 'h' -> 0xFFFFFFFF;
				case 'L' -> 0xFF000000 | liquid;
				default -> 0;
			};
		}
		return new PreviewTexture("bottle", 16, 16, argb);
	}

	/** Vanilla's potion colour: the override, or each visible effect's colour weighted by its level. */
	static int liquidColor(DynamicPotionSpec potion, DynamicAlchemy alchemy) {
		if (potion.color() >= 0) return potion.color();
		int red = 0;
		int green = 0;
		int blue = 0;
		int weight = 0;
		for (DynamicPotionEffect effect : potion.effects()) {
			Integer color = effectColor(effect.effectId(), alchemy);
			if (color == null) continue;
			int level = effect.amplifier() + 1;
			red += level * (color >> 16 & 255);
			green += level * (color >> 8 & 255);
			blue += level * (color & 255);
			weight += level;
		}
		return weight == 0 ? 0x385DC6 : (red / weight) << 16 | (green / weight) << 8 | blue / weight;
	}

	private static Integer effectColor(Identifier id, DynamicAlchemy alchemy) {
		if (LittleChemistry.MOD_ID.equals(id.getNamespace())) {
			DynamicEffectSpec own = alchemy.effect(id.getPath());
			if (own != null) return own.color();
			for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
				if (definition.alchemy() == null) continue;
				DynamicEffectSpec existing = definition.alchemy().effect(id.getPath());
				if (existing != null) return existing.color();
			}
			return null;
		}
		try {
			return BuiltInRegistries.MOB_EFFECT.get(id).map(holder -> holder.value().getColor() & 0xFFFFFF).orElse(null);
		} catch (RuntimeException | LinkageError unavailable) {
			return null;
		}
	}

	private static String number(double value) {
		return value == Math.rint(value) ? Long.toString((long) value) : String.format(Locale.ROOT, "%.3f", value)
				.replaceAll("0+$", "");
	}
}
