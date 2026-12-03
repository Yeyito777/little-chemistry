package com.yeyito.littlechemistry.client.food;

import com.yeyito.littlechemistry.food.FoodHudMath;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * Draws a {@link FoodTooltip}: a row of hunger shanks and a row of gold saturation outlines, spaced like the hunger
 * bar. A value too big for one row shows as a single icon and a count instead.
 */
public final class ClientFoodTooltip implements ClientTooltipComponent {
	private static final Identifier FOOD_EMPTY = Identifier.withDefaultNamespace("hud/food_empty");
	private static final Identifier FOOD_FULL = Identifier.withDefaultNamespace("hud/food_full");
	private static final Identifier FOOD_HALF = Identifier.withDefaultNamespace("hud/food_half");
	private static final int ROW_HEIGHT = 10;
	private static final int TEXT_COLOR = 0xFFDDDDDD;

	private final int nutrition;
	private final float saturation;
	private final int hungerIcons;
	private final int saturationIcons;

	public ClientFoodTooltip(FoodTooltip tooltip) {
		this.nutrition = tooltip.nutrition();
		this.saturation = tooltip.saturation();
		this.hungerIcons = FoodHudMath.icons(nutrition);
		this.saturationIcons = FoodHudMath.icons(saturation);
	}

	private int rows() {
		return (hungerIcons > 0 ? 1 : 0) + (saturationIcons > 0 ? 1 : 0);
	}

	@Override
	public int getHeight(Font font) {
		return rows() * ROW_HEIGHT + 2;
	}

	@Override
	public int getWidth(Font font) {
		return Math.max(rowWidth(font, hungerIcons, nutrition), rowWidth(font, saturationIcons, saturation));
	}

	private static int rowWidth(Font font, int icons, float points) {
		if (icons == 0) return 0;
		if (icons <= FoodHudMath.MAX_ROW_ICONS) return icons * 8 + 1;
		return 11 + font.width("x" + FoodHudMath.iconCount(points));
	}

	@Override
	public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
		int rowY = y;
		if (hungerIcons > 0) {
			if (hungerIcons <= FoodHudMath.MAX_ROW_ICONS) {
				for (int icon = 0; icon < hungerIcons; icon++) {
					hunger(graphics, FoodHudMath.fill(nutrition, icon), x + icon * 8, rowY);
				}
			} else {
				hunger(graphics, FoodHudMath.Fill.FULL, x, rowY);
				count(graphics, font, nutrition, x, rowY);
			}
			rowY += ROW_HEIGHT;
		}
		if (saturationIcons > 0) {
			if (saturationIcons <= FoodHudMath.MAX_ROW_ICONS) {
				for (int icon = 0; icon < saturationIcons; icon++) {
					int quarters = FoodHudMath.saturationQuarters(saturation, icon);
					graphics.blitSprite(RenderPipelines.GUI_TEXTURED, FoodHud.SATURATION[Math.max(1, quarters) - 1],
							x + icon * 8, rowY, 9, 9);
				}
			} else {
				graphics.blitSprite(RenderPipelines.GUI_TEXTURED, FoodHud.SATURATION[3], x, rowY, 9, 9);
				count(graphics, font, saturation, x, rowY);
			}
		}
	}

	private static void hunger(GuiGraphicsExtractor graphics, FoodHudMath.Fill fill, int x, int y) {
		graphics.blitSprite(RenderPipelines.GUI_TEXTURED, FOOD_EMPTY, x, y, 9, 9);
		if (fill != FoodHudMath.Fill.NONE) {
			graphics.blitSprite(RenderPipelines.GUI_TEXTURED, fill == FoodHudMath.Fill.FULL ? FOOD_FULL : FOOD_HALF,
					x, y, 9, 9);
		}
	}

	private static void count(GuiGraphicsExtractor graphics, Font font, float points, int x, int y) {
		graphics.text(font, "x" + FoodHudMath.iconCount(points), x + 11, y + 1, TEXT_COLOR, true);
	}
}
