package com.yeyito.littlechemistry.crafting.judge;

import java.util.List;

/**
 * A goal a host declares up front (data-driven), e.g. a station its own recipes require before the AI has made it.
 * Seeding is idempotent by {@link JudgeText#goalId id}: a goal already there keeps its state and gains what is new.
 */
public record GoalSeed(String id, String name, String description, String station, String kind, String hint,
		List<String> neededFor, List<GoalProduce> produces, String source) {
	public GoalSeed {
		neededFor = neededFor == null ? List.of() : List.copyOf(neededFor);
		produces = produces == null ? List.of() : List.copyOf(produces);
		source = source == null || source.isBlank() ? "host" : source.strip();
	}
}
