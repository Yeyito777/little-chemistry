package com.yeyito.littlechemistry.food;

import java.util.Locale;

/**
 * The numbers behind the food tooltip and HUD overlays, kept free of game classes so they can be tested directly.
 * Every rule here mirrors vanilla's FoodData: two points per icon, saturation capped at the food level, exhaustion
 * draining a point of saturation (or hunger once saturation is gone) each time it passes four.
 */
public final class FoodHudMath {
	public static final int MAX_FOOD = 20;
	public static final float EXHAUSTION_DROP = 4.0F;
	public static final float MAX_EXHAUSTION = 40.0F;
	/** Natural regeneration needs at least this much food. */
	public static final int HEAL_LEVEL = 18;
	/** Exhaustion added for each point healed while not saturated. */
	public static final float EXHAUSTION_HEAL = 6.0F;
	/** A row never holds more icons than the hunger bar does; bigger values collapse to one icon and a count. */
	public static final int MAX_ROW_ICONS = 10;

	private FoodHudMath() {
	}

	public enum Fill {NONE, HALF, FULL}

	/** Icons needed to show {@code points}, two points per icon, a remainder taking one more. */
	public static int icons(float points) {
		if (!(points > 0)) return 0;
		return (int) Math.ceil(points / 2.0F - 1.0E-4F);
	}

	/** How icon {@code icon} (0 = first) is filled for a whole-point value such as hunger. */
	public static Fill fill(int points, int icon) {
		int halves = points - icon * 2;
		if (halves >= 2) return Fill.FULL;
		return halves == 1 ? Fill.HALF : Fill.NONE;
	}

	/**
	 * Quarters (0-4) of the saturation outline drawn around icon {@code icon}: each icon holds two saturation, a
	 * quarter per half point. Any saturation at all shows at least a quarter, so a nearly spent reserve stays visible.
	 */
	public static int saturationQuarters(float saturation, int icon) {
		float rest = saturation - icon * 2.0F;
		if (!(rest > 0)) return 0;
		return Math.min(4, (int) Math.ceil(rest * 2.0F - 1.0E-4F));
	}

	/** Count shown next to a single icon when a value needs more than a row: icons, with a half when needed. */
	public static String iconCount(float points) {
		float icons = Math.round(points / 2.0F * 10.0F) / 10.0F;
		if (icons == Math.rint(icons)) return Integer.toString((int) icons);
		return String.format(Locale.ROOT, "%.1f", icons);
	}

	public static int foodAfterEating(int food, int nutrition) {
		return Math.clamp((long) food + nutrition, 0, MAX_FOOD);
	}

	/** Vanilla adds the food first, then caps saturation at the new food level. */
	public static float saturationAfterEating(int food, float saturation, int nutrition, float addedSaturation) {
		return Math.clamp(saturation + addedSaturation, 0.0F, foodAfterEating(food, nutrition));
	}

	/** Share of the way to the next saturation or hunger point drop, 0 to 1. */
	public static float exhaustionFraction(float exhaustion) {
		return Math.clamp(exhaustion / EXHAUSTION_DROP, 0.0F, 1.0F);
	}

	/**
	 * Health natural regeneration would restore from this food state if the player did nothing else, following
	 * FoodData.tick: while saturated at full food, each heal spends up to six saturation's worth of exhaustion for
	 * a sixth of that in health; otherwise, at 18+ food, each heal is one point for six exhaustion. Exhaustion drains
	 * between heals (ten or eighty ticks apart), so it is settled fully before each one.
	 */
	public static float estimateHealthGain(float health, float maxHealth, int food, float saturation, float exhaustion,
			boolean naturalRegeneration) {
		if (!naturalRegeneration || !(health < maxHealth)) return 0.0F;
		float room = maxHealth - health;
		float healed = 0.0F;
		for (int guard = 0; guard < 100_000 && healed < room; guard++) {
			while (exhaustion > EXHAUSTION_DROP) {
				exhaustion -= EXHAUSTION_DROP;
				if (saturation > 0.0F) saturation = Math.max(saturation - 1.0F, 0.0F);
				else food = Math.max(food - 1, 0);
			}
			if (saturation > 0.0F && food >= MAX_FOOD) {
				// Saturation only falls at a drain, so every heal until then spends the same amount: take them at once.
				float spent = Math.min(saturation, 6.0F);
				int untilDrain = (int) Math.floor((EXHAUSTION_DROP - exhaustion) / spent) + 1;
				int untilFull = (int) Math.ceil((room - healed) / (spent / 6.0F));
				int heals = Math.max(1, Math.min(untilDrain, untilFull));
				healed += heals * spent / 6.0F;
				exhaustion = Math.min(exhaustion + heals * spent, MAX_EXHAUSTION);
			} else if (food >= HEAL_LEVEL) {
				healed += 1.0F;
				exhaustion = Math.min(exhaustion + EXHAUSTION_HEAL, MAX_EXHAUSTION);
			} else {
				break;
			}
		}
		return Math.min(healed, room);
	}

	/** Alpha for the flashing previews: a slow triangle wave so the preview reads as "not yet". */
	public static float flashAlpha(long millis) {
		float phase = (millis % 1200L) / 1200.0F;
		float wave = phase < 0.5F ? phase * 2.0F : 2.0F - phase * 2.0F;
		return 0.2F + 0.65F * wave;
	}
}
