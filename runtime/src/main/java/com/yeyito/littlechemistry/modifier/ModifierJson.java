package com.yeyito.littlechemistry.modifier;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * JSON form of modifiers and rules: the catalog's, and the one hosts write their hand-made modifiers in.
 *
 * <pre>{@code
 * {"id": "vampiric", "name": "Vampiric", "polarity": "buff", "color": "8A0F2A", "targets": ["mob", "melee"],
 *  "stats": [{"stat": "attribute", "key": "max_health", "amount": 0.2, "operation": "add_multiplied_base"}],
 *  "rules": [{"on": "hit", "then": [{"do": "heal", "amount": 0.3, "of": "damage"}]}]}
 * }</pre>
 */
public final class ModifierJson {
	private ModifierJson() {
	}

	public static JsonObject encode(DynamicModifierSpec spec) {
		JsonObject json = new JsonObject();
		json.addProperty("id", spec.id());
		json.addProperty("name", spec.name());
		json.addProperty("polarity", spec.polarity().serializedName());
		json.addProperty("color", String.format(Locale.ROOT, "%06X", spec.color()));
		if (!spec.description().isEmpty()) json.addProperty("description", spec.description());
		JsonArray targets = new JsonArray();
		for (ModifierTarget target : spec.targets()) targets.add(target.serializedName());
		json.add("targets", targets);
		if (spec.scope() != null) json.addProperty("scope", spec.scope().serializedName());
		if (spec.maxStacks() != 1) json.addProperty("maxStacks", spec.maxStacks());
		if (!spec.group().isEmpty()) json.addProperty("group", spec.group());
		json.addProperty("weight", spec.weight());
		if (spec.rarity() != 0) json.addProperty("rarity", spec.rarity());
		if (spec.lifetime() != 0) json.addProperty("lifetime", spec.lifetime());
		if (!spec.tags().isEmpty()) {
			JsonArray tags = new JsonArray();
			spec.tags().forEach(tags::add);
			json.add("tags", tags);
		}
		encodeRules(spec.rules(), json);
		return json;
	}

	/** Adds {@code stats} and {@code rules} arrays to {@code into} (omitted when empty). */
	public static void encodeRules(ModifierRules rules, JsonObject into) {
		if (!rules.stats().isEmpty()) {
			JsonArray stats = new JsonArray();
			for (ModifierStat stat : rules.stats()) {
				JsonObject value = new JsonObject();
				value.addProperty("stat", stat.stat());
				if (!stat.key().isEmpty()) value.addProperty("key", stat.key());
				value.addProperty("amount", stat.amount());
				if (!stat.operation().isEmpty()) value.addProperty("operation", stat.operation());
				if (!stat.when().isEmpty()) value.add("when", conditions(stat.when()));
				stats.add(value);
			}
			into.add("stats", stats);
		}
		if (!rules.rules().isEmpty()) {
			JsonArray list = new JsonArray();
			for (ModifierRule rule : rules.rules()) {
				JsonObject value = new JsonObject();
				value.addProperty("on", rule.trigger().serializedName());
				if (rule.trigger() == ModifierTrigger.TICK) value.addProperty("every", rule.interval());
				if (!rule.when().isEmpty()) value.add("when", conditions(rule.when()));
				JsonArray then = new JsonArray();
				for (RuleAction action : rule.then()) {
					JsonObject entry = new JsonObject();
					entry.addProperty("do", action.type());
					action.args().entrySet().stream().sorted(Map.Entry.comparingByKey())
							.forEach(arg -> entry.addProperty(arg.getKey(), arg.getValue()));
					then.add(entry);
				}
				value.add("then", then);
				list.add(value);
			}
			into.add("rules", list);
		}
	}

	private static JsonArray conditions(List<RuleCondition> conditions) {
		JsonArray array = new JsonArray();
		for (RuleCondition condition : conditions) {
			JsonObject entry = new JsonObject();
			entry.addProperty("if", condition.type());
			condition.args().entrySet().stream().sorted(Map.Entry.comparingByKey())
					.forEach(arg -> entry.addProperty(arg.getKey(), arg.getValue()));
			array.add(entry);
		}
		return array;
	}

	public static DynamicModifierSpec decode(JsonObject json) {
		String id = string(json, "id", null);
		try {
			List<ModifierTarget> targets = new ArrayList<>();
			if (json.has("targets")) {
				for (JsonElement target : json.getAsJsonArray("targets")) targets.add(ModifierTarget.parse(target.getAsString()));
			}
			List<String> tags = new ArrayList<>();
			if (json.has("tags")) for (JsonElement tag : json.getAsJsonArray("tags")) tags.add(tag.getAsString());
			String color = string(json, "color", "FFFFFF");
			if (color.startsWith("#")) color = color.substring(1);
			return new DynamicModifierSpec(id, string(json, "name", null),
					ModifierPolarity.parse(string(json, "polarity", null)), Integer.parseInt(color, 16),
					string(json, "description", ""), targets,
					json.has("scope") ? ItemScope.parse(json.get("scope").getAsString()) : null,
					json.has("maxStacks") ? json.get("maxStacks").getAsInt() : 1, string(json, "group", ""),
					json.has("weight") ? json.get("weight").getAsInt() : 10,
					json.has("rarity") ? json.get("rarity").getAsInt() : 0,
					json.has("lifetime") ? json.get("lifetime").getAsInt() : 0, tags, decodeRules(json));
		} catch (RuntimeException failure) {
			throw new IllegalArgumentException("Modifier '" + id + "': " + failure.getMessage(), failure);
		}
	}

	/** Reads {@code stats} and {@code rules} arrays of {@code json} (either may be absent). */
	public static ModifierRules decodeRules(JsonObject json) {
		List<ModifierStat> stats = new ArrayList<>();
		if (json.has("stats")) {
			for (JsonElement element : json.getAsJsonArray("stats")) {
				JsonObject value = element.getAsJsonObject();
				stats.add(new ModifierStat(string(value, "stat", null), string(value, "key", ""),
						value.get("amount").getAsDouble(), string(value, "operation", ""), conditions(value)));
			}
		}
		List<ModifierRule> rules = new ArrayList<>();
		if (json.has("rules")) {
			for (JsonElement element : json.getAsJsonArray("rules")) {
				JsonObject value = element.getAsJsonObject();
				List<RuleAction> then = new ArrayList<>();
				if (value.has("then")) {
					for (JsonElement entry : value.getAsJsonArray("then")) {
						JsonObject action = entry.getAsJsonObject();
						then.add(new RuleAction(string(action, "do", null), args(action, "do")));
					}
				}
				rules.add(new ModifierRule(ModifierTrigger.parse(string(value, "on", null)),
						value.has("every") ? value.get("every").getAsInt() : 0, conditions(value), then));
			}
		}
		return new ModifierRules(stats, rules);
	}

	private static List<RuleCondition> conditions(JsonObject json) {
		List<RuleCondition> conditions = new ArrayList<>();
		if (!json.has("when")) return conditions;
		for (JsonElement entry : json.getAsJsonArray("when")) {
			JsonObject condition = entry.getAsJsonObject();
			conditions.add(new RuleCondition(string(condition, "if", null), args(condition, "if")));
		}
		return conditions;
	}

	private static Map<String, String> args(JsonObject json, String typeKey) {
		Map<String, String> args = new LinkedHashMap<>();
		for (Map.Entry<String, JsonElement> entry : json.entrySet()) {
			if (entry.getKey().equals(typeKey)) continue;
			JsonElement value = entry.getValue();
			if (!value.isJsonPrimitive()) throw new IllegalArgumentException("Argument '" + entry.getKey() + "' must be a plain value");
			String text = value.getAsString();
			if (value.getAsJsonPrimitive().isNumber()) {
				double number = value.getAsDouble();
				if (number == Math.rint(number) && Math.abs(number) < 1e15) text = Long.toString((long) number);
			}
			args.put(entry.getKey(), text);
		}
		return args;
	}

	private static String string(JsonObject json, String key, String fallback) {
		if (!json.has(key) || json.get(key).isJsonNull()) {
			if (fallback == null) throw new IllegalArgumentException("missing '" + key + "'");
			return fallback;
		}
		return json.get(key).getAsString();
	}

	/** Every modifier in a JSON array or {@code {"modifiers": [...]}} document. */
	public static List<DynamicModifierSpec> decodeAll(String text) {
		JsonElement root = JsonParser.parseString(text);
		JsonArray array = root.isJsonArray() ? root.getAsJsonArray() : root.getAsJsonObject().getAsJsonArray("modifiers");
		List<DynamicModifierSpec> specs = new ArrayList<>();
		for (JsonElement element : array) specs.add(decode(element.getAsJsonObject()));
		return specs;
	}
}
