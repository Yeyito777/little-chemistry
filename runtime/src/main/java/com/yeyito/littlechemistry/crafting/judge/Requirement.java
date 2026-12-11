package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonObject;

import java.util.Locale;

/**
 * One thing a refused craft is missing: an ingredient, a station, a higher tier, or something else. {@code item} is the
 * id of an existing item ({@code minecraft:furnace}, {@code little_chemistry:coke}) or null when it does not exist yet;
 * then {@code goal} names the goal the refusal opened for it.
 */
public record Requirement(Kind kind, String name, String item, String description, String goal) {
	public static final int MAX_NAME = 48;
	public static final int MAX_DESCRIPTION = 160;

	public Requirement {
		if (kind == null) kind = Kind.OTHER;
		name = JudgeText.label(name, MAX_NAME);
		if (name.isEmpty()) throw new IllegalArgumentException("A requirement needs a name");
		item = item == null || item.isBlank() ? null : item.strip();
		description = JudgeText.line(description, MAX_DESCRIPTION);
		goal = goal == null || goal.isBlank() ? null : goal.strip();
	}

	public static Requirement station(String name, String item) {
		return new Requirement(Kind.STATION, name, item, "", null);
	}

	public boolean exists() {
		return item != null;
	}

	public Requirement withGoal(String goal) {
		return new Requirement(kind, name, item, description, goal);
	}

	public Requirement withItem(String item) {
		return new Requirement(kind, name, item, description, goal);
	}

	public JsonObject toJson() {
		JsonObject json = new JsonObject();
		json.addProperty("kind", kind.serializedName());
		json.addProperty("name", name);
		if (item != null) json.addProperty("item", item);
		if (!description.isEmpty()) json.addProperty("description", description);
		if (goal != null) json.addProperty("goal", goal);
		return json;
	}

	public static Requirement fromJson(JsonObject json) {
		return new Requirement(Kind.parse(JudgeText.string(json, "kind")), JudgeText.string(json, "name"),
				JudgeText.string(json, "item"), JudgeText.string(json, "description"), JudgeText.string(json, "goal"));
	}

	public enum Kind {
		INGREDIENT, STATION, TIER, OTHER;

		public String serializedName() {
			return name().toLowerCase(Locale.ROOT);
		}

		public static Kind parse(String value) {
			if (value == null) return OTHER;
			for (Kind kind : values()) if (kind.serializedName().equalsIgnoreCase(value.strip())) return kind;
			return OTHER;
		}
	}
}
