package com.yeyito.littlechemistry.crafting.judge;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Every judgement given in a world, keyed by {@link JudgeRequest#key()}, so the same station, items and request always
 * get the same answer (no re-rolling). {@code <world>/little-chemistry/judgements.json}; server thread only.
 */
public final class JudgementStore {
	public static final String FILE = "judgements.json";
	private static final Logger LOGGER = LoggerFactory.getLogger("little_chemistry/judge");
	private final Path file;
	private final Map<String, Entry> entries = new LinkedHashMap<>();

	public JudgementStore(Path file) {
		this.file = file;
	}

	public JudgementStore load() {
		try {
			JsonObject root = JudgeFiles.read(file);
			if (root != null && root.get("judgements") instanceof JsonArray array) {
				for (JsonElement element : array) {
					try {
						JsonObject json = element.getAsJsonObject();
						entries.put(json.get("key").getAsString(), new Entry(Judgement.fromJson(json.getAsJsonObject("judgement")),
								JudgeText.string(json, "station"), JudgeText.string(json, "request"),
								json.has("at") ? json.get("at").getAsLong() : 0L));
					} catch (RuntimeException skipped) {
						LOGGER.warn("Skipping an unreadable judgement in {}: {}", file, skipped.getMessage());
					}
				}
			}
		} catch (IOException | RuntimeException broken) {
			LOGGER.error("Could not read {}; starting with no judgements", file, broken);
		}
		return this;
	}

	public Judgement find(String key) {
		Entry entry = entries.get(key);
		return entry == null ? null : entry.judgement();
	}

	public void put(JudgeRequest request, Judgement judgement) {
		entries.put(request.key(), new Entry(judgement, request.stationKey(), request.request(), System.currentTimeMillis()));
		save();
	}

	/** Replaces the judgement under {@code key} (a build that finished becomes a grant of what it made). */
	public void replace(String key, Judgement judgement) {
		Entry entry = entries.get(key);
		if (entry == null) return;
		entries.put(key, new Entry(judgement, entry.station(), entry.request(), entry.at()));
		save();
	}

	public void remove(String key) {
		if (entries.remove(key) != null) save();
	}

	/** Forgets judgements that grant a deleted item or whose items include one. */
	public void forget(Set<String> deletedItems, Predicate<String> keyReferences) {
		boolean dirty = entries.entrySet().removeIf(entry -> deletedItems.contains(entry.getValue().judgement().item())
				|| keyReferences.test(entry.getKey()));
		if (dirty) save();
	}

	public int size() {
		return entries.size();
	}

	private void save() {
		JsonObject root = new JsonObject();
		root.addProperty("format", 1);
		JsonArray array = new JsonArray();
		entries.forEach((key, entry) -> {
			JsonObject json = new JsonObject();
			json.addProperty("key", key);
			if (entry.station() != null) json.addProperty("station", entry.station());
			if (entry.request() != null) json.addProperty("request", entry.request());
			json.addProperty("at", entry.at());
			json.add("judgement", entry.judgement().toJson());
			array.add(json);
		});
		root.add("judgements", array);
		try {
			JudgeFiles.write(file, root);
		} catch (IOException failure) {
			LOGGER.error("Could not save {}", file, failure);
		}
	}

	private record Entry(Judgement judgement, String station, String request, long at) {
	}
}
