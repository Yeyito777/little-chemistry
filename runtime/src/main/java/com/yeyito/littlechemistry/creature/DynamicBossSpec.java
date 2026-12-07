package com.yeyito.littlechemistry.creature;

import com.yeyito.littlechemistry.content.ValidationProblems;
import net.minecraft.world.BossEvent;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Makes a generated mob a boss: a boss bar (its display name, {@code color} pink/blue/red/green/yellow/purple/white,
 * {@code overlay} progress/notched_6/notched_10/notched_12/notched_20, optional darkened sky and fog) shown to players
 * near it, health-driven {@code phases}, an arena it stays in, music, and boss immunities (suffocation, cramming,
 * drowning, leashes, portals, despawning). {@code arenaRadius} 0 lets it roam; otherwise it never leaves a circle of
 * that radius around where it spawned and drops targets outside it, and the bar shows within the arena plus 16 blocks
 * (48 blocks when it roams). {@code music} is a {@code "loop": true} content sound of this entity (see sounds.md),
 * {@code "boss"} for Minecraft's boss music, or null; it plays while players are in range.
 */
public record DynamicBossSpec(String color, String overlay, boolean darkenSky, boolean fog, double arenaRadius,
		@Nullable String music, List<DynamicBossPhase> phases) {
	public static final String VANILLA_MUSIC = "boss";

	public DynamicBossSpec {
		color(color);
		overlay(overlay);
		if (!Double.isFinite(arenaRadius) || arenaRadius < 0.0 || arenaRadius > 96.0) {
			ValidationProblems.report("Boss arenaRadius must be 0-96 blocks");
		}
		if (music != null && music.isBlank()) music = null;
		phases = List.copyOf(phases == null ? List.of() : phases);
		if (phases.size() > 8) ValidationProblems.report("A boss has at most 8 phases");
		double previous = 2.0;
		for (DynamicBossPhase phase : phases) {
			if (phase.belowHealth() >= previous) {
				ValidationProblems.report("Boss phases must be listed with strictly decreasing belowHealth");
			}
			previous = phase.belowHealth();
		}
		if (!phases.isEmpty() && phases.getFirst().belowHealth() != 1.0) {
			ValidationProblems.report("The first boss phase must start at belowHealth 1.0");
		}
	}

	/** A boss bar with no phases, arena, or music. */
	public static DynamicBossSpec of(String color, String overlay) {
		return new DynamicBossSpec(color, overlay, false, false, 0.0, null, List.of());
	}

	public DynamicBossSpec withPhases(DynamicBossPhase... value) {
		return new DynamicBossSpec(color, overlay, darkenSky, fog, arenaRadius, music, List.of(value));
	}

	public DynamicBossSpec withArena(double radius) {
		return new DynamicBossSpec(color, overlay, darkenSky, fog, radius, music, phases);
	}

	public DynamicBossSpec withMusic(String value) {
		return new DynamicBossSpec(color, overlay, darkenSky, fog, arenaRadius, value, phases);
	}

	public DynamicBossSpec withSky(boolean darken, boolean withFog) {
		return new DynamicBossSpec(color, overlay, darken, withFog, arenaRadius, music, phases);
	}

	/** Phase index for a health fraction: the last phase whose threshold the health has reached. */
	public int phaseFor(double healthFraction) {
		int index = 0;
		for (int i = 0; i < phases.size(); i++) if (healthFraction <= phases.get(i).belowHealth()) index = i;
		return index;
	}

	public @Nullable DynamicBossPhase phase(int index) {
		return index >= 0 && index < phases.size() ? phases.get(index) : null;
	}

	/** Blocks within which players see the bar and hear the music. */
	public double barRange() {
		return arenaRadius > 0.0 ? arenaRadius + 16.0 : 48.0;
	}

	public static BossEvent.BossBarColor color(String value) {
		try {
			return BossEvent.BossBarColor.valueOf(value.toUpperCase(Locale.ROOT));
		} catch (RuntimeException invalid) {
			ValidationProblems.report("Unknown boss bar color '" + value + "'; use " + names(BossEvent.BossBarColor.values()));
			return BossEvent.BossBarColor.PURPLE;
		}
	}

	public static BossEvent.BossBarOverlay overlay(String value) {
		try {
			return BossEvent.BossBarOverlay.valueOf(value.toUpperCase(Locale.ROOT));
		} catch (RuntimeException invalid) {
			ValidationProblems.report("Unknown boss bar overlay '" + value + "'; use "
					+ names(BossEvent.BossBarOverlay.values()));
			return BossEvent.BossBarOverlay.PROGRESS;
		}
	}

	private static String names(Enum<?>[] values) {
		List<String> names = new ArrayList<>();
		for (Enum<?> value : values) names.add(value.name().toLowerCase(Locale.ROOT));
		return String.join(", ", names);
	}
}
