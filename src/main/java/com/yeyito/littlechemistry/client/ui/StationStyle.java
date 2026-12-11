package com.yeyito.littlechemistry.client.ui;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.ArrayList;
import java.util.List;

/** Little Chemistry's station look: a near-black panel, glass-cyan accent, dark slots, Loot Tint rarity. */
public final class StationStyle {
	public static final int BLACK = 0xFF000000;
	public static final int BG = 0xFF101216;
	public static final int CARD = 0xFF15181E;
	public static final int RING = 0xFF2A333D;
	public static final int RING_HI = 0xFF3C4A57;
	public static final int ACCENT = 0xFF4FE0C8;
	public static final int ACCENT_DARK = 0xFF236A60;
	public static final int TEXT = 0xFFE6E8EC;
	public static final int DIM = 0xFF8A939E;
	public static final int FAINT = 0xFF555E68;
	public static final int SLOT_BG = 0xFF0A0B0E;
	public static final int SLOT_RING = 0xFF262C34;
	public static final int TRACK = 0xFF1E232A;
	public static final int OK = 0xFF5ED84E;
	public static final int BAD = 0xFFFF5A4A;
	public static final int WARN = 0xFFFFB33B;
	public static final int NEW = 0xFFB25BFF;

	private StationStyle() {
	}

	/** The station panel: black edge, ring, dark fill, accent corner studs. */
	public static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x, y, x + w, y + h, BLACK);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, RING);
		g.fill(x + 2, y + 2, x + w - 2, y + h - 2, BG);
		g.fill(x + 1, y + 1, x + 2, y + 2, ACCENT_DARK);
		g.fill(x + w - 2, y + 1, x + w - 1, y + 2, ACCENT_DARK);
		g.fill(x + 1, y + h - 2, x + 2, y + h - 1, ACCENT_DARK);
		g.fill(x + w - 2, y + h - 2, x + w - 1, y + h - 1, ACCENT_DARK);
	}

	/** An inset card with an optional coloured left edge. */
	public static void card(GuiGraphicsExtractor g, int x, int y, int w, int h, int edge) {
		g.fill(x, y, x + w, y + h, SLOT_RING);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, CARD);
		if ((edge >>> 24) != 0) g.fill(x, y + 1, x + 2, y + h - 1, edge);
	}

	/** A slot frame whose top-left is (x, y); the item goes at (x + 1, y + 1) for size 18. */
	public static void slot(GuiGraphicsExtractor g, int x, int y, int size, int ring) {
		g.fill(x, y, x + size, y + size, ring);
		g.fill(x + 1, y + 1, x + size - 1, y + size - 1, SLOT_BG);
	}

	public static void hline(GuiGraphicsExtractor g, int x0, int x1, int y, int color) {
		g.fill(x0, y, x1, y + 1, color);
	}

	/** A right-pointing progress arrow {@code w} wide, 9 tall, filled to {@code fraction}. */
	public static void arrow(GuiGraphicsExtractor g, int x, int y, int w, double fraction, int color) {
		int filled = (int) Math.round(w * Math.max(0, Math.min(1, fraction)));
		for (int i = 0; i < w; i++) {
			int c = i < filled ? color : 0xFF2A3038;
			int head = i - (w - 6);
			if (head < 0) g.fill(x + i, y + 3, x + i + 1, y + 6, c);
			else g.fill(x + i, y + head, x + i + 1, y + 9 - head, c);
		}
	}

	public static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, double fraction, int color) {
		g.fill(x, y, x + w, y + h, TRACK);
		int filled = (int) Math.round(w * Math.max(0, Math.min(1, fraction)));
		if (filled > 0) g.fill(x, y, x + filled, y + h, color);
	}

	/** A hand crank: a wheel of radius 8 around (cx, cy) with an arm and knob at {@code angle} radians. */
	public static void crank(GuiGraphicsExtractor g, int cx, int cy, double angle, boolean held, boolean hovered) {
		int rim = held ? ACCENT_DARK : hovered ? RING_HI : RING;
		for (int t = 0; t < 48; t++) {
			double a = t * Math.PI * 2 / 48;
			int px = (int) Math.round(cx + Math.cos(a) * 8);
			int py = (int) Math.round(cy + Math.sin(a) * 8);
			g.fill(px, py, px + 1, py + 1, rim);
		}
		int arm = held ? ACCENT : hovered ? TEXT : DIM;
		double ex = cx + Math.cos(angle) * 7;
		double ey = cy + Math.sin(angle) * 7;
		for (int s = 0; s <= 8; s++) {
			int px = (int) Math.round(cx + (ex - cx) * s / 8.0);
			int py = (int) Math.round(cy + (ey - cy) * s / 8.0);
			g.fill(px, py, px + 1, py + 1, arm);
		}
		g.fill(cx - 1, cy - 1, cx + 2, cy + 2, arm);
		int kx = (int) Math.round(ex);
		int ky = (int) Math.round(ey);
		g.fill(kx - 1, ky - 1, kx + 2, ky + 2, held ? TEXT : arm);
	}

	private static final String[] MANUAL = {"....##...", "...#..#..", "...#..#..", "....##...", ".....#...", ".....#...",
			"..####...", "..#......", "..#......"};
	private static final String[] POWERED = {".....##..", "....##...", "...##....", "..######.", "....##...", "...##....",
			"..##.....", ".##......", "........."};
	private static final String[] AUTOMATED = {"...###...", ".#.#.#.#.", "..#####..", "###...###", ".##...##.",
			"###...###", "..#####..", ".#.#.#.#.", "...###..."};

	/** A 9x9 glyph for a work mode: crank, bolt, cog. */
	public static void modeGlyph(GuiGraphicsExtractor g, int x, int y, CraftPanel.WorkMode mode, int color) {
		String[] rows = switch (mode) {
			case MANUAL -> MANUAL;
			case POWERED -> POWERED;
			case AUTOMATED -> AUTOMATED;
		};
		for (int j = 0; j < rows.length; j++) {
			for (int i = 0; i < rows[j].length(); i++) {
				if (rows[j].charAt(i) == '#') g.fill(x + i, y + j, x + i + 1, y + j + 1, color);
			}
		}
	}

	/** A small filled badge with text, e.g. "New goal". Returns its width. */
	public static int badge(GuiGraphicsExtractor g, Font font, int x, int y, String label, int color) {
		int w = font.width(label) + 6;
		g.fill(x, y, x + w, y + 10, LootTint.argb(color, 0x40));
		g.text(font, label, x + 3, y + 1, color, false);
		return w;
	}

	/** Lines of {@code text} wrapped to {@code width}, at most {@code maxLines}, the last ending in ".." if cut. */
	public static List<FormattedCharSequence> wrap(Font font, String text, int width, int maxLines) {
		List<FormattedCharSequence> all = font.split(Component.literal(text == null ? "" : text), width);
		if (all.size() <= maxLines) return all;
		List<FormattedCharSequence> lines = new ArrayList<>(all.subList(0, maxLines - 1));
		StringBuilder rest = new StringBuilder();
		for (int i = maxLines - 1; i < all.size(); i++) {
			all.get(i).accept((index, style, codePoint) -> {
				rest.appendCodePoint(codePoint);
				return true;
			});
			rest.append(' ');
		}
		String last = font.plainSubstrByWidth(rest.toString().trim(), width - font.width(".."));
		lines.add(Component.literal(last.stripTrailing() + "..").getVisualOrderText());
		return lines;
	}

	public static String fit(Font font, String text, int width) {
		if (text == null) return "";
		if (font.width(text) <= width) return text;
		return font.plainSubstrByWidth(text, width - font.width("..")).stripTrailing() + "..";
	}
}
