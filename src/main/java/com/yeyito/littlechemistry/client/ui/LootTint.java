package com.yeyito.littlechemistry.client.ui;

import com.yeyito.littlechemistry.content.DynamicRarity;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Little Chemistry's item rarity look, "Loot Tint" (ported from the Backrooms mod's approved design): a slot fills
 * from below in the tier's colour, the tooltip gets a frame in that colour, a "&lt;Tier&gt; Item" line and a thin rule.
 * Common items stay vanilla. The six tiers are the runtime's {@link DynamicRarity}; the colours are LC's palette.
 */
public final class LootTint {
	/** Common, uncommon, rare, epic, legendary, mythical (RGB). */
	public static final int[] PALETTE = com.yeyito.littlechemistry.LootTintPalette.RGB;
	private static final int[] TINT_MAX_ALPHA = {0, 70, 90, 105, 125, 140};
	/** Precomputed 16 row colours per tier (ARGB), so a slot costs 16 fills and no maths. */
	private static final int[][] ROWS = new int[PALETTE.length][16];
	static final String MARKER = "little_chemistry:rarity/";

	static {
		for (int tier = 1; tier < PALETTE.length; tier++) {
			for (int row = 0; row < 16; row++) {
				ROWS[tier][row] = argb(PALETTE[tier], (int) (TINT_MAX_ALPHA[tier] * Math.pow(row / 15.0, 1.6)));
			}
		}
	}

	private LootTint() {
	}

	public static int argb(int rgb, int alpha) {
		return (Math.clamp(alpha, 0, 255) << 24) | (rgb & 0xFFFFFF);
	}

	public static int scale(int rgb, float k) {
		int r = Math.min(255, (int) (((rgb >> 16) & 0xFF) * k));
		int g = Math.min(255, (int) (((rgb >> 8) & 0xFF) * k));
		int b = Math.min(255, (int) ((rgb & 0xFF) * k));
		return (r << 16) | (g << 8) | b;
	}

	public static DynamicRarity tier(ItemStack stack) {
		return DynamicRarity.of(stack);
	}

	/** Bottom-up tint behind the 16x16 item at (x, y); common draws nothing. */
	public static void slot(GuiGraphicsExtractor g, int x, int y, ItemStack stack) {
		if (stack == null || stack.isEmpty()) return;
		slot(g, x, y, tier(stack));
	}

	public static void slot(GuiGraphicsExtractor g, int x, int y, DynamicRarity rarity) {
		int k = rarity.ordinal();
		if (k == 0) return;
		int[] rows = ROWS[k];
		for (int i = 0; i < 16; i++) {
			if ((rows[i] >>> 24) != 0) g.fill(x, y + i, x + 16, y + i + 1, rows[i]);
		}
		if (k >= 3) g.fill(x, y + 15, x + 16, y + 16, argb(PALETTE[k], 170 + 20 * (k - 3)));
	}

	/** Tooltip sprite style ({@code tooltip/rarity_<tier>_background|frame}), or null for common. */
	public static Identifier tooltipStyle(DynamicRarity rarity) {
		if (rarity == null || rarity == DynamicRarity.COMMON) return null;
		return Identifier.fromNamespaceAndPath("little_chemistry", "rarity_" + rarity.serializedName());
	}

	/** The tier named by a tooltip line's insertion marker, or null. */
	public static DynamicRarity fromMarker(String insertion) {
		if (insertion == null || !insertion.startsWith(MARKER)) return null;
		try {
			return DynamicRarity.parse(insertion.substring(MARKER.length()));
		} catch (IllegalArgumentException unknown) {
			return null;
		}
	}

	/** Thin rule under the "&lt;Tier&gt; Item" line. */
	public record Rule(int rgb) implements ClientTooltipComponent {
		@Override public int getHeight(Font font) { return 3; }
		@Override public int getWidth(Font font) { return 0; }
		@Override
		public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor g) {
			g.fill(x, y + 1, x + w, y + 2, argb(rgb, 70));
		}
	}
}
