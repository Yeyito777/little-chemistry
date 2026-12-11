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
		String reason, List<Requirement> needs) {
	public static final int MAX_REASON = 240;
	public static final int MAX_BRIEF = 600;
	public static final int MAX_NAME = 48;
	public static final int MAX_NEEDS = 4;

	public Judgement {
		if (verdict == null) throw new IllegalArgumentException("A judgement needs a verdict");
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

	public boolean refused() {
		return verdict == Verdict.REFUSE;
	}

	/** This refusal with its needs replaced (goal ids filled in, station first). */
	public Judgement withNeeds(List<Requirement> replaced) {
		return new Judgement(verdict, item, count, name, brief, goal, reason, replaced);
	}

	public Judgement withGoal(String goalId, String goalName) {
		return new Judgement(verdict, item, count, goalName == null ? name : goalName, brief, goalId, reason, needs);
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
		return new Judgement(verdict, JudgeText.string(json, "item"), JudgeText.integer(json, "count", 1),
				JudgeText.string(json, "name"), JudgeText.string(json, "brief"), JudgeText.string(json, "goal"),
				JudgeText.string(json, "reason"), needs);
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
