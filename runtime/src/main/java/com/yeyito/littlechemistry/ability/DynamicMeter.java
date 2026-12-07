package com.yeyito.littlechemistry.ability;

import com.yeyito.littlechemistry.content.ValidationProblems;

/**
 * A per-player resource an invention declares (mana, heat, sanity, charge...). Values are saved with the player,
 * synced to their client, clamped to {@code min..max}, and move by {@code regenPerSecond} toward {@code max}
 * (positive) or {@code min} (negative) every tick. A change that moves the value away from that resting bound pauses
 * regeneration for {@code regenDelayTicks}.
 *
 * <p>Other content refers to it as {@code <content>:<id>}; its own content just uses {@code <id>}.</p>
 */
public record DynamicMeter(String id, String label, double min, double max, double initial, double regenPerSecond,
		int regenDelayTicks, boolean resetOnDeath) {
	public static final int MAX_REGEN_DELAY_TICKS = 20 * 60 * 10;

	public DynamicMeter {
		DynamicAbilitySpec.requireId(id, "Meter");
		label = DynamicAbilitySpec.label(label, "Meter '" + id + "' label");
		if (!Double.isFinite(min) || !Double.isFinite(max) || !Double.isFinite(initial)
				|| !Double.isFinite(regenPerSecond)) {
			throw new IllegalArgumentException("Meter '" + id + "' needs finite numbers");
		}
		if (!(min < max)) ValidationProblems.report("Meter '" + id + "' needs min < max");
		if (Math.abs(min) > 1.0E6 || Math.abs(max) > 1.0E6) {
			ValidationProblems.report("Meter '" + id + "' bounds must stay within -1000000..1000000");
		}
		if (initial < min || initial > max) {
			ValidationProblems.report("Meter '" + id + "' initial value " + initial + " is outside " + min + ".." + max);
		}
		if (Math.abs(regenPerSecond) > Math.abs(max - min) * 20.0 + 1.0E-9) {
			ValidationProblems.report("Meter '" + id + "' regenPerSecond may move at most 20 full ranges per second");
		}
		if (regenDelayTicks < 0 || regenDelayTicks > MAX_REGEN_DELAY_TICKS) {
			ValidationProblems.report("Meter '" + id + "' regenDelayTicks must be 0.." + MAX_REGEN_DELAY_TICKS);
		}
	}

	/** A meter from {@code min} to {@code max} starting at {@code min}, with no regeneration. */
	public static DynamicMeter of(String id, String label, double min, double max) {
		return new DynamicMeter(id, label, min, max, min, 0.0, 0, false);
	}

	public DynamicMeter withInitial(double value) {
		return new DynamicMeter(id, label, min, max, value, regenPerSecond, regenDelayTicks, resetOnDeath);
	}

	/** Units per second: positive refills toward max (mana), negative drains toward min (heat cooling off). */
	public DynamicMeter withRegen(double perSecond) {
		return new DynamicMeter(id, label, min, max, initial, perSecond, regenDelayTicks, resetOnDeath);
	}

	/** Ticks regeneration waits after the value moves away from its resting bound (spending, heating up). */
	public DynamicMeter withRegenDelay(int ticks) {
		return new DynamicMeter(id, label, min, max, initial, regenPerSecond, ticks, resetOnDeath);
	}

	/** Back to {@code initial} when the player respawns (otherwise the value survives death). */
	public DynamicMeter withResetOnDeath(boolean reset) {
		return new DynamicMeter(id, label, min, max, initial, regenPerSecond, regenDelayTicks, reset);
	}

	/** The bound regeneration moves toward, or NaN when the meter does not regenerate. */
	public double rest() {
		if (regenPerSecond > 0) return max;
		if (regenPerSecond < 0) return min;
		return Double.NaN;
	}

	public double clamp(double value) {
		if (Double.isNaN(value)) return initial;
		return Math.max(min, Math.min(max, value));
	}

	/** True when moving from {@code before} to {@code after} goes away from the resting bound. */
	public boolean movesAwayFromRest(double before, double after) {
		if (regenPerSecond > 0) return after < before;
		if (regenPerSecond < 0) return after > before;
		return false;
	}

	/** One regeneration step of {@code ticks} ticks. */
	public double regenerate(double value, int ticks) {
		if (regenPerSecond == 0 || ticks <= 0) return value;
		return clamp(value + regenPerSecond * ticks / 20.0);
	}
}
