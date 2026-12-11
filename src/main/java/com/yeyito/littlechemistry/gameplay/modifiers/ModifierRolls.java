package com.yeyito.littlechemistry.gameplay.modifiers;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.yeyito.littlechemistry.modifier.DynamicModifierSpec;
import com.yeyito.littlechemistry.modifier.ModifierPolarity;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Little Chemistry's roll rates ({@code rolls.json}): how often mobs and items come with modifiers. */
public record ModifierRolls(Mobs mobs, Items items, Essence essence) {
	public record Mobs(Map<Difficulty, Double> base, double regionalDifficulty, double fullMoon,
			Map<String, Double> dimensions, double otherDimensions, int belowY, double belowBonus, double max,
			Set<EntitySpawnReason> reasons, Set<EntitySpawnReason> halfReasons, double extraRollFactor,
			int maxModifiers, boolean passiveRolls, Set<String> neverRoll, Set<String> neverRollTags) {
		/** The chance a mob spawning here gets its first modifier. */
		public double chance(Difficulty difficulty, double specialMultiplier, boolean fullMoonNight, String dimension,
				int y, EntitySpawnReason reason) {
			if (!reasons.contains(reason) && !halfReasons.contains(reason)) return 0;
			double chance = base.getOrDefault(difficulty, 0.0);
			if (chance <= 0) return 0;
			chance += regionalDifficulty * Math.max(0, Math.min(1, specialMultiplier));
			if (fullMoonNight) chance += fullMoon;
			Double bonus = dimensions.get(dimension);
			if (bonus != null) chance += bonus;
			else if (!dimension.startsWith("minecraft:")) chance += otherDimensions;
			if (y < belowY) chance += belowBonus;
			chance = Math.min(max, chance);
			return halfReasons.contains(reason) ? chance / 2 : chance;
		}

		/** How many modifiers a mob gets with first-roll chance {@code chance}: each further one at chance x factor^n. */
		public int count(RandomSource random, double chance) {
			int count = 0;
			double p = chance;
			while (count < maxModifiers && random.nextDouble() < p) {
				count++;
				p *= extraRollFactor;
			}
			return count;
		}
	}

	public record Items(double crafted, double chests, double fishing, double mobDrops, double curseWeight) {
	}

	public record Essence(double dropChance, int applyLevels, int rerollLevels, int rerollLapis) {
	}

	public static ModifierRolls parse(String text) {
		JsonObject root = JsonParser.parseString(text).getAsJsonObject();
		JsonObject mobs = root.getAsJsonObject("mobs");
		Map<Difficulty, Double> base = new EnumMap<>(Difficulty.class);
		JsonObject baseJson = mobs.getAsJsonObject("base");
		for (Difficulty difficulty : Difficulty.values()) {
			String key = difficulty.getSerializedName();
			if (baseJson.has(key)) base.put(difficulty, chance(baseJson, key));
		}
		Map<String, Double> dimensions = new HashMap<>();
		if (mobs.has("dimensions")) {
			for (Map.Entry<String, JsonElement> entry : mobs.getAsJsonObject("dimensions").entrySet()) {
				dimensions.put(entry.getKey(), entry.getValue().getAsDouble());
			}
		}
		Mobs mobRolls = new Mobs(base, number(mobs, "regionalDifficulty", 0), number(mobs, "fullMoon", 0), dimensions,
				number(mobs, "otherDimensions", 0), (int) number(mobs, "belowY", 0), number(mobs, "belowBonus", 0),
				number(mobs, "max", 1), reasons(mobs, "reasons"), reasons(mobs, "halfReasons"),
				number(mobs, "extraRollFactor", 0), (int) number(mobs, "maxModifiers", 1),
				!mobs.has("passiveRolls") || mobs.get("passiveRolls").getAsBoolean(), strings(mobs, "neverRoll"),
				strings(mobs, "neverRollTags"));
		JsonObject items = root.getAsJsonObject("items");
		Items itemRolls = new Items(chance(items, "crafted"), chance(items, "chests"), chance(items, "fishing"),
				chance(items, "mobDrops"), number(items, "curseWeight", 1));
		JsonObject essence = root.getAsJsonObject("essence");
		Essence essenceRules = new Essence(chance(essence, "dropChance"), (int) number(essence, "applyLevels", 0),
				(int) number(essence, "rerollLevels", 0), (int) number(essence, "rerollLapis", 0));
		return new ModifierRolls(mobRolls, itemRolls, essenceRules);
	}

	/**
	 * A weighted pick among {@code candidates} passing {@code filter}: each weighs its own weight, curses scaled by
	 * {@code curseWeight}; weight 0 never rolls.
	 */
	public static DynamicModifierSpec pick(RandomSource random, List<DynamicModifierSpec> candidates,
			Predicate<DynamicModifierSpec> filter, double curseWeight) {
		List<DynamicModifierSpec> pool = new ArrayList<>();
		List<Double> weights = new ArrayList<>();
		double total = 0;
		for (DynamicModifierSpec spec : candidates) {
			if (spec.weight() <= 0 || !filter.test(spec)) continue;
			double weight = spec.weight() * (spec.polarity() == ModifierPolarity.CURSE ? curseWeight : 1);
			if (weight <= 0) continue;
			pool.add(spec);
			weights.add(weight);
			total += weight;
		}
		if (pool.isEmpty()) return null;
		double at = random.nextDouble() * total;
		for (int index = 0; index < pool.size(); index++) {
			at -= weights.get(index);
			if (at < 0) return pool.get(index);
		}
		return pool.getLast();
	}

	private static double chance(JsonObject json, String key) {
		double value = number(json, key, 0);
		if (value < 0 || value > 1) throw new IllegalArgumentException("'" + key + "' must be a chance 0-1, got " + value);
		return value;
	}

	private static double number(JsonObject json, String key, double fallback) {
		return json.has(key) ? json.get(key).getAsDouble() : fallback;
	}

	private static Set<String> strings(JsonObject json, String key) {
		Set<String> values = new LinkedHashSet<>();
		if (json.has(key)) for (JsonElement element : json.getAsJsonArray(key)) values.add(element.getAsString());
		return values;
	}

	private static Set<EntitySpawnReason> reasons(JsonObject json, String key) {
		Set<EntitySpawnReason> values = new LinkedHashSet<>();
		if (!json.has(key)) return values;
		JsonArray array = json.getAsJsonArray(key);
		for (JsonElement element : array) {
			values.add(EntitySpawnReason.valueOf(element.getAsString().toUpperCase(Locale.ROOT)));
		}
		return values;
	}
}
