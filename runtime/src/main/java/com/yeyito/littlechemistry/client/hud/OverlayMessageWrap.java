package com.yeyito.littlechemistry.client.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

/**
 * Action-bar messages (machine read-outs, meters) are one line in vanilla and run off both screen edges when long.
 * Wider than {@link #maxWidth} they are split into centred lines; the last line keeps vanilla's position and earlier
 * lines stack above it, so short messages look exactly as before.
 */
public final class OverlayMessageWrap {
	/** Widest a line may be, in GUI pixels, before wrapping (about a chat line). */
	static final int MAX_LINE = 320;
	static final int MARGIN = 20;
	static final int LINE_HEIGHT = 10;

	private OverlayMessageWrap() {
	}

	static int maxWidth(int guiWidth) {
		return Math.max(80, Math.min(MAX_LINE, guiWidth - 2 * MARGIN));
	}

	/** Top of line {@code index} of {@code count}, relative to vanilla's single-line {@code y}. */
	static int lineY(int y, int index, int count) {
		return y - (count - 1 - index) * LINE_HEIGHT;
	}

	/**
	 * Draws {@code message} wrapped, centred on the current origin (vanilla translates to the action bar's centre).
	 * Returns false when it fits on one line, leaving vanilla to draw it.
	 */
	public static boolean draw(GuiGraphicsExtractor graphics, Font font, Component message, int width, int y, int color) {
		int max = maxWidth(graphics.guiWidth());
		if (width <= max) return false;
		List<FormattedCharSequence> lines = font.split(message, max);
		if (lines.size() <= 1) return false;
		int background = Minecraft.getInstance().options.getBackgroundColor(0.0F);
		for (int i = 0; i < lines.size(); i++) {
			FormattedCharSequence line = lines.get(i);
			int lineWidth = font.width(line);
			int x = -lineWidth / 2;
			int top = lineY(y, i, lines.size());
			if (background != 0) graphics.fill(x - 2, top - 1, x + lineWidth + 2, top + 9, ARGB.multiply(background, color));
			graphics.text(font, line, x, top, color, true);
		}
		return true;
	}
}
