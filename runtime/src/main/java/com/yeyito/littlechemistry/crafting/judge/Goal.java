package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A named thing that does not exist yet but that the game is waiting for: the judge named it as missing, or a host
 * seeded it. Crafting toward a goal makes exactly that item; it is then {@link Status#MADE} as {@code madeAs}.
 *
 * @param id          {@link JudgeText#goalId} of the name, the goal's identity
 * @param station     where it should be made (a name or station key; may be empty)
 * @param kind        what it is: {@code item}, {@code block}, {@code workstation}, ... (free text, may be empty)
 * @param hint        what it is expected to take (free text, may be empty)
 * @param neededFor   items or names this goal unlocks
 * @param produces    exact recipes granted with no AI once the goal is made
 * @param askedBy     who or what asked: player UUIDs, a host source ({@code realism}), or {@code judge}
 */
public record Goal(String id, String name, String description, String station, String kind, String hint,
		List<String> neededFor, List<GoalProduce> produces, List<String> askedBy, Status status, String madeAs,
		long created) {
	public static final int MAX_DESCRIPTION = 200;

	public Goal {
		name = JudgeText.label(name, Judgement.MAX_NAME);
		if (name.isEmpty()) throw new IllegalArgumentException("A goal needs a name");
		id = id == null || id.isBlank() ? JudgeText.goalId(name) : id.strip();
		description = JudgeText.line(description, MAX_DESCRIPTION);
		station = JudgeText.line(station, 64);
		kind = JudgeText.line(kind, 24).toLowerCase(Locale.ROOT);
		hint = JudgeText.line(hint, MAX_DESCRIPTION);
		neededFor = neededFor == null ? List.of() : List.copyOf(new LinkedHashSet<>(neededFor));
		produces = produces == null ? List.of() : List.copyOf(produces);
		askedBy = askedBy == null ? List.of() : List.copyOf(new LinkedHashSet<>(askedBy));
		status = status == null ? Status.OPEN : status;
		madeAs = madeAs == null || madeAs.isBlank() ? null : madeAs;
	}

	public boolean open() {
		return status == Status.OPEN;
	}

	Goal made(String item) {
		return new Goal(id, name, description, station, kind, hint, neededFor, produces, askedBy, Status.MADE, item, created);
	}

	/** This goal with what another request adds: who asked, what it unlocks, and any blanks filled. */
	Goal merged(Goal other) {
		Set<String> asked = new LinkedHashSet<>(askedBy);
		asked.addAll(other.askedBy);
		Set<String> needed = new LinkedHashSet<>(neededFor);
		needed.addAll(other.neededFor);
		return new Goal(id, name, description.isEmpty() ? other.description : description,
				station.isEmpty() ? other.station : station, kind.isEmpty() ? other.kind : kind,
				hint.isEmpty() ? other.hint : hint, List.copyOf(needed), produces.isEmpty() ? other.produces : produces,
				List.copyOf(asked), status, madeAs, created);
	}

	/** The goal as the judge reads it (short). */
	public JsonObject toContext() {
		JsonObject json = new JsonObject();
		json.addProperty("goal", id);
		json.addProperty("name", name);
		if (!description.isEmpty()) json.addProperty("description", description);
		if (!station.isEmpty()) json.addProperty("station", station);
		if (!hint.isEmpty()) json.addProperty("expects", hint);
		if (!neededFor.isEmpty()) json.add("unlocks", strings(neededFor));
		if (!produces.isEmpty()) json.add("produces", GoalProduce.listToJson(produces));
		return json;
	}

	public JsonObject toJson() {
		JsonObject json = new JsonObject();
		json.addProperty("id", id);
		json.addProperty("name", name);
		json.addProperty("description", description);
		json.addProperty("station", station);
		json.addProperty("kind", kind);
		json.addProperty("hint", hint);
		json.add("neededFor", strings(neededFor));
		if (!produces.isEmpty()) json.add("produces", GoalProduce.listToJson(produces));
		json.add("askedBy", strings(askedBy));
		json.addProperty("status", status.name().toLowerCase(Locale.ROOT));
		if (madeAs != null) json.addProperty("madeAs", madeAs);
		json.addProperty("created", created);
		return json;
	}

	public static Goal fromJson(JsonObject json) {
		Status status = "made".equalsIgnoreCase(JudgeText.string(json, "status")) ? Status.MADE : Status.OPEN;
		long created = json.has("created") ? json.get("created").getAsLong() : 0L;
		return new Goal(JudgeText.string(json, "id"), JudgeText.string(json, "name"),
				JudgeText.string(json, "description"), JudgeText.string(json, "station"), JudgeText.string(json, "kind"),
				JudgeText.string(json, "hint"), list(json.get("neededFor")), GoalProduce.listFromJson(json.get("produces")),
				list(json.get("askedBy")), status,
				JudgeText.string(json, "madeAs"), created);
	}

	static JsonArray strings(List<String> values) {
		JsonArray array = new JsonArray();
		values.forEach(array::add);
		return array;
	}

	static List<String> list(JsonElement element) {
		List<String> values = new ArrayList<>();
		if (element instanceof JsonArray array) {
			for (JsonElement value : array) if (value.isJsonPrimitive()) values.add(value.getAsString());
		}
		return values;
	}

	public enum Status {
		OPEN, MADE
	}
}
