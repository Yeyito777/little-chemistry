package com.yeyito.littlechemistry.ability.layout;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The player's HUD layout per server (the catalog's server id), keyed by element: {@code <content>#<index>:<kind>}
 * for a generated HUD piece (its index in the content's HUD list), or a {@code @}-name for Little Chemistry's own
 * HUD parts ({@link #ABILITY_BAR}, {@link #VEHICLE}). Elements without an entry keep the AI's layout.
 */
public final class HudLayoutStore {
	public static final int VERSION = 1;
	public static final String ABILITY_BAR = "@abilities";
	public static final String VEHICLE = "@vehicle";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private final Map<String, Map<String, HudPlacement>> servers = new LinkedHashMap<>();
	private boolean grid;

	public static String elementKey(String content, int index, String kind) {
		return content + "#" + index + ":" + kind;
	}

	public boolean grid() {
		return grid;
	}

	public void setGrid(boolean value) {
		grid = value;
	}

	public HudPlacement get(String server, String key) {
		Map<String, HudPlacement> placements = servers.get(server);
		return placements == null ? null : placements.get(key);
	}

	/** This server's placements (read-only view; empty when none). */
	public Map<String, HudPlacement> placements(String server) {
		Map<String, HudPlacement> placements = servers.get(server);
		return placements == null ? Map.of() : Collections.unmodifiableMap(placements);
	}

	public void set(String server, String key, HudPlacement placement) {
		if (placement == null || placement.isDefault()) {
			reset(server, key);
			return;
		}
		servers.computeIfAbsent(server, unused -> new LinkedHashMap<>()).put(key, placement);
	}

	/** Back to the AI's layout; returns whether anything changed. */
	public boolean reset(String server, String key) {
		Map<String, HudPlacement> placements = servers.get(server);
		if (placements == null || placements.remove(key) == null) return false;
		if (placements.isEmpty()) servers.remove(server);
		return true;
	}

	public boolean resetAll(String server) {
		return servers.remove(server) != null;
	}

	/**
	 * Drops this server's placements of generated elements that no longer exist ({@code existing} holds every current
	 * element key); Little Chemistry's own parts stay. Returns whether anything was removed.
	 */
	public boolean prune(String server, Set<String> existing) {
		Map<String, HudPlacement> placements = servers.get(server);
		if (placements == null) return false;
		boolean changed = placements.keySet().removeIf(key -> !key.startsWith("@") && !existing.contains(key));
		if (placements.isEmpty()) servers.remove(server);
		return changed;
	}

	public String toJson() {
		JsonObject root = new JsonObject();
		root.addProperty("version", VERSION);
		root.addProperty("grid", grid);
		JsonObject all = new JsonObject();
		servers.forEach((server, placements) -> {
			JsonObject object = new JsonObject();
			placements.forEach((key, placement) -> object.add(key, toJson(placement)));
			all.add(server, object);
		});
		root.add("servers", all);
		return GSON.toJson(root);
	}

	private static JsonObject toJson(HudPlacement placement) {
		JsonObject object = new JsonObject();
		if (placement.moved()) {
			object.addProperty("h", side(placement.h(), "left", "right"));
			object.addProperty("v", side(placement.v(), "top", "bottom"));
			object.addProperty("x", placement.dx());
			object.addProperty("y", placement.dy());
			object.addProperty("scale", placement.scale());
		}
		if (placement.hidden()) object.addProperty("hidden", true);
		return object;
	}

	private static String side(int anchor, String start, String end) {
		return anchor < 0 ? start : anchor > 0 ? end : "center";
	}

	private static int side(String value, String start, String end) {
		if (start.equals(value)) return -1;
		if (end.equals(value)) return 1;
		return 0;
	}

	/** Reads {@link #toJson()}'s form, skipping anything malformed. */
	public static HudLayoutStore fromJson(String json) {
		HudLayoutStore store = new HudLayoutStore();
		if (json == null || json.isBlank()) return store;
		JsonElement root = JsonParser.parseString(json);
		if (!root.isJsonObject()) return store;
		JsonObject object = root.getAsJsonObject();
		if (object.has("grid") && object.get("grid").isJsonPrimitive()) store.grid = object.get("grid").getAsBoolean();
		JsonElement all = object.get("servers");
		if (all == null || !all.isJsonObject()) return store;
		for (var server : all.getAsJsonObject().entrySet()) {
			if (!server.getValue().isJsonObject()) continue;
			for (var entry : server.getValue().getAsJsonObject().entrySet()) {
				try {
					HudPlacement placement = placement(entry.getValue());
					if (placement != null) store.set(server.getKey(), entry.getKey(), placement);
				} catch (RuntimeException malformed) {
					// Skip this one entry.
				}
			}
		}
		return store;
	}

	private static HudPlacement placement(JsonElement element) {
		if (!element.isJsonObject()) return null;
		JsonObject object = element.getAsJsonObject();
		boolean hidden = object.has("hidden") && object.get("hidden").getAsBoolean();
		if (!object.has("x") || !object.has("y")) return hidden ? HudPlacement.HIDDEN : null;
		return new HudPlacement(true,
				side(object.has("h") ? object.get("h").getAsString() : "left", "left", "right"),
				side(object.has("v") ? object.get("v").getAsString() : "top", "top", "bottom"),
				object.get("x").getAsInt(), object.get("y").getAsInt(),
				object.has("scale") ? object.get("scale").getAsFloat() : 1.0F, hidden);
	}
}
