package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The world's goals: named things not made yet that requests and hosts are waiting for, shared by every player
 * ({@code <world>/little-chemistry/goals.json}). Server thread only; {@link CraftJudgeService} owns one per server.
 */
public final class GoalRegistry {
	public static final String FILE = "goals.json";
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/goals");
	private final Path file;
	private final Map<String, Goal> goals = new LinkedHashMap<>();
	private Runnable changed = () -> {
	};

	public GoalRegistry(Path file) {
		this.file = file;
	}

	/** Loads the file; a broken file is set aside, never silently replaced. */
	public GoalRegistry load() {
		try {
			JsonObject root = JudgeFiles.read(file);
			if (root != null && root.get("goals") instanceof JsonArray array) {
				for (JsonElement element : array) {
					try {
						Goal goal = Goal.fromJson(element.getAsJsonObject());
						goals.put(goal.id(), goal);
					} catch (RuntimeException skipped) {
						LOGGER.warn("Skipping an unreadable goal in {}: {}", file, skipped.getMessage());
					}
				}
			}
		} catch (IOException | RuntimeException broken) {
			LOGGER.error("Could not read {}; starting with no goals", file, broken);
		}
		return this;
	}

	public void onChange(Runnable listener) {
		this.changed = listener == null ? () -> {
		} : listener;
	}

	public Collection<Goal> all() {
		return List.copyOf(goals.values());
	}

	public List<Goal> open() {
		return goals.values().stream().filter(Goal::open).toList();
	}

	public Optional<Goal> find(String idOrName) {
		if (idOrName == null) return Optional.empty();
		Goal goal = goals.get(idOrName.strip());
		return goal != null ? Optional.of(goal) : Optional.ofNullable(goals.get(JudgeText.goalId(idOrName)));
	}

	/**
	 * Opens a goal or adds to the one already there (same id): who asked, what it unlocks, missing description,
	 * station or hint. A goal already made stays made. Returns the stored goal.
	 */
	public Goal open(String name, String description, String station, String kind, String hint,
			List<String> neededFor, String askedBy) {
		Goal incoming = new Goal(null, name, description, station, kind, hint, neededFor, List.of(),
				askedBy == null ? List.of() : List.of(askedBy), Goal.Status.OPEN, null, System.currentTimeMillis());
		Goal existing = goals.get(incoming.id());
		Goal stored = existing == null ? incoming : existing.merged(incoming);
		if (!stored.equals(existing)) {
			goals.put(stored.id(), stored);
			save();
		}
		return stored;
	}

	/** Seeds host goals (idempotent by id). */
	public void seed(List<GoalSeed> seeds) {
		boolean dirty = false;
		for (GoalSeed seed : seeds) {
			Goal incoming;
			try {
				incoming = new Goal(seed.id(), seed.name(), seed.description(), seed.station(), seed.kind(), seed.hint(),
						seed.neededFor(), seed.produces(), List.of(seed.source()), Goal.Status.OPEN, null,
						System.currentTimeMillis());
			} catch (IllegalArgumentException invalid) {
				LOGGER.warn("Skipping goal seed {}: {}", seed, invalid.getMessage());
				continue;
			}
			Goal existing = goals.get(incoming.id());
			Goal stored = existing == null ? incoming : existing.merged(incoming);
			if (!incoming.produces().isEmpty() && !incoming.produces().equals(stored.produces())) {
				stored = new Goal(stored.id(), stored.name(), stored.description(), stored.station(), stored.kind(),
						stored.hint(), stored.neededFor(), incoming.produces(), stored.askedBy(), stored.status(),
						stored.madeAs(), stored.created());
			}
			if (!stored.equals(existing)) {
				goals.put(stored.id(), stored);
				dirty = true;
			}
		}
		if (dirty) save();
	}

	/** Marks a goal made by {@code item} (a content or item id). */
	public void markMade(String id, String item) {
		Goal goal = goals.get(id);
		if (goal == null || !goal.open()) return;
		goals.put(id, goal.made(item));
		save();
	}

	/** Reopens goals made by items that no longer exist. */
	public void reopenMadeBy(Set<String> items) {
		boolean dirty = false;
		for (Map.Entry<String, Goal> entry : goals.entrySet()) {
			Goal goal = entry.getValue();
			if (!goal.open() && goal.madeAs() != null && items.contains(goal.madeAs())) {
				entry.setValue(new Goal(goal.id(), goal.name(), goal.description(), goal.station(), goal.kind(),
						goal.hint(), goal.neededFor(), goal.produces(), goal.askedBy(), Goal.Status.OPEN, null,
						goal.created()));
				dirty = true;
			}
		}
		if (dirty) save();
	}

	/**
	 * Up to {@code limit} open goals for the judge's context: those whose name, unlocks or hint share a word with
	 * {@code text} first, then the newest.
	 */
	public List<Goal> relevant(String text, int limit) {
		Set<String> words = words(text);
		List<Goal> open = new ArrayList<>(open());
		open.sort(Comparator.comparingInt((Goal goal) -> -overlap(goal, words)).thenComparingLong(goal -> -goal.created()));
		return open.subList(0, Math.min(limit, open.size()));
	}

	static int overlap(Goal goal, Set<String> words) {
		if (words.isEmpty()) return 0;
		int score = 0;
		Set<String> name = words(goal.name());
		for (String word : name) if (words.contains(word)) score += 4;
		for (String unlocked : goal.neededFor()) for (String word : words(unlocked)) if (words.contains(word)) score += 2;
		for (String word : words(goal.hint())) if (words.contains(word)) score++;
		return score;
	}

	static Set<String> words(String text) {
		Set<String> words = new java.util.HashSet<>();
		for (String word : JudgeText.requestKey(text == null ? "" : text.replace('_', ' ').replace(':', ' ')).split(" ")) {
			if (word.length() >= 3 && !Set.of("the", "and", "with", "minecraft", "little", "chemistry").contains(word)) {
				words.add(word.endsWith("s") && word.length() > 3 ? word.substring(0, word.length() - 1) : word);
			}
		}
		return words;
	}

	private void save() {
		JsonObject root = new JsonObject();
		root.addProperty("format", 1);
		JsonArray array = new JsonArray();
		goals.values().forEach(goal -> array.add(goal.toJson()));
		root.add("goals", array);
		try {
			JudgeFiles.write(file, root);
		} catch (IOException failure) {
			LOGGER.error("Could not save {}", file, failure);
		}
		changed.run();
	}
}
