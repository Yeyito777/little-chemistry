package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.content.ValidationProblems;
import org.jspecify.annotations.Nullable;

/**
 * One boss phase. The boss enters it once its health falls to {@code belowHealth} of the maximum (the first phase uses
 * 1.0) and never goes back. On entering: the bar takes {@code color} (null keeps the boss's), movement speed and attack
 * damage are multiplied, it is invulnerable for {@code shieldSeconds}, minions are summoned, {@code music} replaces the
 * boss music (null keeps it), and {@code CreatureEventBehavior} gets {@code BOSS_PHASE}. The rig reads the phase index
 * as {@code boss_phase}.
 */
public record DynamicBossPhase(String name, double belowHealth, @Nullable String color, double speedMultiplier,
		double damageMultiplier, int shieldSeconds, @Nullable DynamicMinions minions, @Nullable String music) {
	public DynamicBossPhase {
		if (name == null || name.isBlank() || name.length() > 48) ValidationProblems.report("Boss phase names are 1-48 characters");
		if (!Double.isFinite(belowHealth) || belowHealth <= 0.0 || belowHealth > 1.0) {
			ValidationProblems.report("Boss phase belowHealth must be in (0, 1]");
		}
		if (color != null) DynamicBossSpec.color(color);
		if (!Double.isFinite(speedMultiplier) || speedMultiplier < 0.1 || speedMultiplier > 5.0) {
			ValidationProblems.report("Boss phase speedMultiplier must be 0.1-5");
		}
		if (!Double.isFinite(damageMultiplier) || damageMultiplier < 0.0 || damageMultiplier > 10.0) {
			ValidationProblems.report("Boss phase damageMultiplier must be 0-10");
		}
		if (shieldSeconds < 0 || shieldSeconds > 30) ValidationProblems.report("Boss phase shieldSeconds must be 0-30");
		if (music != null && music.isBlank()) music = null;
	}

	/** A phase with no stat changes, shield, minions, or music change. */
	public static DynamicBossPhase of(String name, double belowHealth) {
		return new DynamicBossPhase(name, belowHealth, null, 1.0, 1.0, 0, null, null);
	}

	public DynamicBossPhase withColor(String value) {
		return new DynamicBossPhase(name, belowHealth, value, speedMultiplier, damageMultiplier, shieldSeconds, minions, music);
	}

	public DynamicBossPhase withStats(double speed, double damage) {
		return new DynamicBossPhase(name, belowHealth, color, speed, damage, shieldSeconds, minions, music);
	}

	public DynamicBossPhase withShield(int seconds) {
		return new DynamicBossPhase(name, belowHealth, color, speedMultiplier, damageMultiplier, seconds, minions, music);
	}

	public DynamicBossPhase withMinions(DynamicMinions value) {
		return new DynamicBossPhase(name, belowHealth, color, speedMultiplier, damageMultiplier, shieldSeconds, value, music);
	}

	public DynamicBossPhase withMusic(String value) {
		return new DynamicBossPhase(name, belowHealth, color, speedMultiplier, damageMultiplier, shieldSeconds, minions, value);
	}
}
