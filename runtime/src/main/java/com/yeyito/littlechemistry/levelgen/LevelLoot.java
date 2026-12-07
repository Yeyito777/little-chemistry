package com.yeyito.littlechemistry.levelgen;

import java.util.ArrayList;
import java.util.List;

/**
 * Items rolled into a container a level places: each entry independently with its chance, a count in min..max, put in
 * a slot chosen per container. Rolls are a pure function of the seed and position. Items are {@code minecraft:...},
 * {@code self}, or {@code content:<name>}.
 */
public final class LevelLoot {
	record Entry(String item, int min, int max, double chance) {
	}

	final List<Entry> entries;

	private LevelLoot(List<Entry> entries) {
		this.entries = List.copyOf(entries);
	}

	public static LevelLoot of() {
		return new LevelLoot(List.of());
	}

	/** Adds {@code item}: present with probability {@code chance} (0-1), {@code min}..{@code max} of it. */
	public LevelLoot add(String item, int min, int max, double chance) {
		if (item == null || item.isBlank()) throw new IllegalArgumentException("Loot item is empty");
		if (min < 1 || max < min || max > 64) throw new IllegalArgumentException("Loot counts are 1..64 with min <= max: " + item);
		if (!(chance > 0 && chance <= 1)) throw new IllegalArgumentException("Loot chance must be in (0, 1]: " + item);
		List<Entry> next = new ArrayList<>(entries);
		next.add(new Entry(item.strip(), min, max, chance));
		if (next.size() > 27) throw new IllegalArgumentException("A container's loot has at most 27 entries");
		return new LevelLoot(next);
	}

	/** Adds {@code item} always, {@code count} of it. */
	public LevelLoot add(String item, int count) {
		return add(item, count, count, 1);
	}
}
