package com.yeyito.littlechemistry.modifier;

/**
 * How a host shows modifiers. Set it once from common init with {@link Modifiers#display(ModifierDisplay)}; every
 * player of that game sees the same.
 *
 * @param namePrefix      put modifier names before mob and item names (player names stay their own)
 * @param nameplates      show a modified mob's name tag when the crosshair is on it, like a named mob
 * @param outline         draw a coloured outline (the first modifier's colour) around modified mobs the player can see
 * @param outlineRange    blocks; mobs farther than this get no outline
 * @param outlineMax      at most this many outlined mobs, nearest first
 * @param tooltips        add modifier lines to item tooltips
 */
public record ModifierDisplay(boolean namePrefix, boolean nameplates, boolean outline,
		double outlineRange, int outlineMax, boolean tooltips) {
	public static final ModifierDisplay DEFAULT = new ModifierDisplay(true, true, false, 24, 24, true);

	public ModifierDisplay {
		outlineRange = Math.max(0, Math.min(128, outlineRange));
		outlineMax = Math.max(0, Math.min(256, outlineMax));
	}

	public ModifierDisplay withOutline(boolean value, double range, int max) {
		return new ModifierDisplay(namePrefix, nameplates, value, range, max, tooltips);
	}

	public ModifierDisplay withNamePrefix(boolean value) {
		return new ModifierDisplay(value, nameplates, outline, outlineRange, outlineMax, tooltips);
	}

	public ModifierDisplay withNameplates(boolean value) {
		return new ModifierDisplay(namePrefix, value, outline, outlineRange, outlineMax, tooltips);
	}

	public ModifierDisplay withTooltips(boolean value) {
		return new ModifierDisplay(namePrefix, nameplates, outline, outlineRange, outlineMax, value);
	}
}
