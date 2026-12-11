package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The judge's answer to one craft request, given before anything is built.
 *
 * <ul>
 *   <li>{@link Verdict#GRANT}: {@code count} of the existing item {@code item}, at once, with no build job;</li>
 *   <li>{@link Verdict#BUILD}: a normal generation job for a new item named {@code name}, briefed by {@code brief}
 *   (and made exactly as the goal {@code goal} when set);</li>
 *   <li>{@link Verdict#REFUSE}: nothing; {@code reason} explains it in-world and {@code needs} lists what is
 *   missing.</li>
 * </ul>
 * {@code reason} is one or two short sentences the player reads for every verdict.
 */
public record Judgement(Verdict verdict, String item, int count, String name, String brief, String goal,
		String reason, List<Requirement> needs, List<Cost> cost) {
	public static final int MAX_REASON = 240;
	public static final int MAX_BRIEF = 600;
	public static final int MAX_NAME = 48;
	public static final int MAX_NEEDS = 4;

	public static final int MAX_COST = 9;

	/** One line of what a grant or build uses up from the offered items ({@code item} as in the request's items). */
	public record Cost(String item, int count) {
		public Cost {
			if (item == null || item.isBlank()) throw new IllegalArgumentException("A cost names an item");
			item = item.strip();
			if (count < 1 || count > 64 * 36) throw new IllegalArgumentException("A cost takes 1 or more of an item");
		}

		JsonObject toJson() {
			JsonObject json = new JsonObject();
			json.addProperty("item", item);
			json.addProperty("count", count);
			return json;
		}
	}

	/** Without a cost (the request's items are its cost, as at crafting grids). */
	public Judgement(Verdict verdict, String item, int count, String name, String brief, String goal, String reason,
			List<Requirement> needs) {
		this(verdict, item, count, name, brief, goal, reason, needs, List.of());
	}

	public Judgement {
		if (verdict == null) throw new IllegalArgumentException("A judgement needs a verdict");
		cost = cost == null || verdict == Verdict.REFUSE ? List.of()
				: List.copyOf(cost.subList(0, Math.min(cost.size(), MAX_COST)));
		item = item == null || item.isBlank() ? null : item.strip();
		name = JudgeText.label(name, MAX_NAME);
		brief = JudgeText.line(brief, MAX_BRIEF);
		goal = goal == null || goal.isBlank() ? null : goal.strip();
		reason = JudgeText.line(reason, MAX_REASON);
		needs = needs == null ? List.of() : List.copyOf(needs.subList(0, Math.min(needs.size(), MAX_NEEDS)));
		switch (verdict) {
			case GRANT -> {
				if (item == null) throw new IllegalArgumentException("A grant names an existing item");
				if (count < 1 || count > 64) throw new IllegalArgumentException("A grant gives 1-64 items");
			}
			case BUILD -> {
				if (name.isEmpty()) throw new IllegalArgumentException("A build names the new item");
				if (count < 1 || count > 64) throw new IllegalArgumentException("A build makes 1-64 items");
			}
			case REFUSE -> {
				if (reason.isEmpty()) throw new IllegalArgumentException("A refusal explains itself");
				count = 0;
			}
		}
	}

	public static Judgement grant(String item, int count, String reason) {
		return new Judgement(Verdict.GRANT, item, count, "", "", null, reason, List.of());
	}

	public static Judgement build(String name, String brief, int count, String goal, String reason) {
		return new Judgement(Verdict.BUILD, null, count, name, brief, goal, reason, List.of());
	}

	public static Judgement refuse(String reason, List<Requirement> needs) {
		return new Judgement(Verdict.REFUSE, null, 0, "", "", null, reason, needs);
	}

	/**
	 * Null, or why this answer's cost does not fit a request that asks for one ({@link JudgeRequest#COST_FROM_ITEMS}):
	 * a grant or build must name a cost, and every line must be among the request's items, at most as many as offered.
	 */
	public @org.jspecify.annotations.Nullable String costProblem(JudgeRequest request) {
		if (!request.costFromItems() || verdict == Verdict.REFUSE) return null;
		if (cost.isEmpty()) return "a grant or build here must list its `cost` from the offered items";
		java.util.Map<String, Integer> wanted = new java.util.LinkedHashMap<>();
		for (Cost line : cost) wanted.merge(line.item(), line.count(), Integer::sum);
		for (var entry : wanted.entrySet()) {
			int held = 0;
			for (com.google.gson.JsonElement element : request.items()) {
				if (element instanceof JsonObject offered && entry.getKey().equals(JudgeText.string(offered, "item"))) {
					held += Math.max(1, JudgeText.integer(offered, "count", 1));
				}
			}
			if (held == 0) return "cost item " + entry.getKey() + " is not among the offered items";
			if (entry.getValue() > held) {
				return "cost asks " + entry.getValue() + " " + entry.getKey() + " but only " + held + " are offered; "
						+ "ask for what is offered or refuse naming what is missing";
			}
		}
		return null;
	}

	public boolean refused() {
		return verdict == Verdict.REFUSE;
	}

	/** This refusal with its needs replaced (goal ids filled in, station first). */
	public Judgement withNeeds(List<Requirement> replaced) {
		return new Judgement(verdict, item, count, name, brief, goal, reason, replaced, cost);
	}

	public Judgement withGoal(String goalId, String goalName) {
		return new Judgement(verdict, item, count, goalName == null ? name : goalName, brief, goalId, reason, needs, cost);
	}

	/** This grant or build with what it uses up from the offered items. */
	public Judgement withCost(List<Cost> replaced) {
		return new Judgement(verdict, item, count, name, brief, goal, reason, needs, replaced);
	}

	/** The station requirement first, so a refusal about the station leads with it. */
	public List<Requirement> orderedNeeds() {
		List<Requirement> ordered = new ArrayList<>();
		for (Requirement need : needs) if (need.kind() == Requirement.Kind.STATION) ordered.add(need);
		for (Requirement need : needs) if (need.kind() == Requirement.Kind.TIER) ordered.add(need);
		for (Requirement need : needs) {
			if (need.kind() != Requirement.Kind.STATION && need.kind() != Requirement.Kind.TIER) ordered.add(need);
		}
		return ordered;
	}

	public JsonObject toJson() {
		JsonObject json = new JsonObject();
		json.addProperty("verdict", verdict.serializedName());
		if (item != null) json.addProperty("item", item);
		if (count > 0) json.addProperty("count", count);
		if (!name.isEmpty()) json.addProperty("name", name);
		if (!brief.isEmpty()) json.addProperty("brief", brief);
		if (goal != null) json.addProperty("goal", goal);
		if (!reason.isEmpty()) json.addProperty("reason", reason);
		if (!needs.isEmpty()) {
			JsonArray encoded = new JsonArray();
			for (Requirement need : needs) encoded.add(need.toJson());
			json.add("needs", encoded);
		}
		if (!cost.isEmpty()) {
			JsonArray encoded = new JsonArray();
			for (Cost line : cost) encoded.add(line.toJson());
			json.add("cost", encoded);
		}
		return json;
	}

	/** Reads a stored judgement; throws {@link IllegalArgumentException} when it is not one. */
	public static Judgement fromJson(JsonObject json) {
		Verdict verdict = Verdict.parse(JudgeText.string(json, "verdict"));
		if (verdict == null) throw new IllegalArgumentException("Unknown verdict " + JudgeText.string(json, "verdict"));
		List<Requirement> needs = new ArrayList<>();
		if (json.get("needs") instanceof JsonArray array) {
			for (JsonElement element : array) {
				if (element instanceof JsonObject need) {
					try {
						needs.add(Requirement.fromJson(need));
					} catch (IllegalArgumentException skipped) {
						// A nameless requirement says nothing; drop it.
					}
				}
			}
		}
		List<Cost> cost = new ArrayList<>();
		if (json.get("cost") instanceof JsonArray array) {
			for (JsonElement element : array) {
				if (!(element instanceof JsonObject line)) continue;
				try {
					cost.add(new Cost(JudgeText.string(line, "item"), JudgeText.integer(line, "count", 1)));
				} catch (IllegalArgumentException skipped) {
					// Checked against the offering later; an unreadable line is simply missing.
				}
			}
		}
		return new Judgement(verdict, JudgeText.string(json, "item"), JudgeText.integer(json, "count", 1),
				JudgeText.string(json, "name"), JudgeText.string(json, "brief"), JudgeText.string(json, "goal"),
				JudgeText.string(json, "reason"), needs, cost);
	}

	public enum Verdict {
		GRANT, BUILD, REFUSE;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Verdict parse(String value) {
			if (value == null) return null;
			for (Verdict verdict : values()) if (verdict.serializedName().equalsIgnoreCase(value.strip())) return verdict;
			return null;
		}
	}
}
