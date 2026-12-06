package com.yeyito.littlechemistry.ability.binds;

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
 * A player's ability bindings that differ from the defaults, per server (the catalog's server id, so two worlds'
 * inventions with the same name never share a binding), keyed {@code content:ability}. A missing entry means "the
 * default": the ability's AI-chosen slot key. {@link AbilityBind#UNBOUND} is stored for a deliberate unbind.
 */
public final class AbilityBindStore {
	public static final int VERSION = 1;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private final Map<String, Map<String, AbilityBind>> servers = new LinkedHashMap<>();

	/** The player's own binding, or null when the ability uses its default. */
	public AbilityBind get(String server, String ability) {
		Map<String, AbilityBind> binds = servers.get(server);
		return binds == null ? null : binds.get(ability);
	}

	public Map<String, AbilityBind> overrides(String server) {
		Map<String, AbilityBind> binds = servers.get(server);
		return binds == null ? Map.of() : Collections.unmodifiableMap(binds);
	}

	public void set(String server, String ability, AbilityBind bind) {
		if (bind == null) {
			reset(server, ability);
			return;
		}
		servers.computeIfAbsent(server, unused -> new LinkedHashMap<>()).put(ability, bind);
	}

	/** Back to the default; returns whether anything changed. */
	public boolean reset(String server, String ability) {
		Map<String, AbilityBind> binds = servers.get(server);
		if (binds == null || binds.remove(ability) == null) return false;
		if (binds.isEmpty()) servers.remove(server);
		return true;
	}

	/** Drops this server's bindings whose ability no longer exists; returns whether anything was removed. */
	public boolean prune(String server, Set<String> existing) {
		Map<String, AbilityBind> binds = servers.get(server);
		if (binds == null) return false;
		boolean changed = binds.keySet().removeIf(ability -> !existing.contains(ability));
		if (binds.isEmpty()) servers.remove(server);
		return changed;
	}

	public String toJson() {
		JsonObject root = new JsonObject();
		root.addProperty("version", VERSION);
		JsonObject all = new JsonObject();
		servers.forEach((server, binds) -> {
			JsonObject object = new JsonObject();
			binds.forEach((ability, bind) -> object.addProperty(ability, bind.serialize()));
			all.add(server, object);
		});
		root.add("servers", all);
		return GSON.toJson(root);
	}

	/** Reads {@link #toJson()}'s form, skipping anything malformed. */
	public static AbilityBindStore fromJson(String json) {
		AbilityBindStore store = new AbilityBindStore();
		if (json == null || json.isBlank()) return store;
		JsonElement root = JsonParser.parseString(json);
		if (!root.isJsonObject() || !root.getAsJsonObject().has("servers")) return store;
		JsonElement all = root.getAsJsonObject().get("servers");
		if (!all.isJsonObject()) return store;
		for (var server : all.getAsJsonObject().entrySet()) {
			if (!server.getValue().isJsonObject()) continue;
			for (var entry : server.getValue().getAsJsonObject().entrySet()) {
				if (!entry.getValue().isJsonPrimitive() || entry.getKey().indexOf(':') <= 0) continue;
				AbilityBind bind = AbilityBind.parse(entry.getValue().getAsString());
				if (bind != null) store.set(server.getKey(), entry.getKey(), bind);
			}
		}
		return store;
	}
}
