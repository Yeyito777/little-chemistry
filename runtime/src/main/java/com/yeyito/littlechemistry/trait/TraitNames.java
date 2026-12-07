package com.yeyito.littlechemistry.trait;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Near-duplicate detection for trait names, so the vocabulary grows by meaning rather than by synonyms. */
public final class TraitNames {
	private static final List<Set<String>> SYNONYMS = List.of(
			Set.of("heat", "hot", "heat_source", "burning", "fiery", "warm", "thermal", "heated", "scorching", "heater"),
			Set.of("cold", "icy", "frozen", "freezing", "chilled", "frosty", "frost", "chill", "cryogenic"),
			Set.of("magnetic", "magnet", "magnetized", "magnetised", "ferromagnetic", "ferrous", "attractable"),
			Set.of("fuel", "burnable_fuel", "fuel_value", "burn_time", "combustible_fuel"),
			Set.of("flammable", "inflammable", "combustible", "burnable", "ignitable"),
			Set.of("explosive", "volatile", "explodes", "bomb", "blast"),
			Set.of("conductive", "conductor", "electrically_conductive"),
			Set.of("electric", "electrical", "charged", "energized", "powered", "voltage"),
			Set.of("toxic", "poisonous", "poison", "venomous", "venom", "noxious"),
			Set.of("radioactive", "radiation", "irradiated", "nuclear"),
			Set.of("holy", "blessed", "sacred", "divine", "hallowed", "consecrated"),
			Set.of("cursed", "unholy", "evil", "demonic", "hexed", "damned"),
			Set.of("magical", "magic", "arcane", "enchanted", "mana", "mystic", "mystical"),
			Set.of("organic", "living", "biological", "biotic"),
			Set.of("edible", "food", "eatable", "consumable", "nutritious"),
			Set.of("sharp", "bladed", "cutting", "edged", "pointed", "spiked"),
			Set.of("metal", "metallic", "metal_type"),
			Set.of("gem", "gemstone", "jewel", "precious_stone"),
			Set.of("luminous", "glowing", "light_source", "bright", "emissive", "radiant"),
			Set.of("liquid", "fluid", "wet"),
			Set.of("heavy", "dense", "weight", "massive"),
			Set.of("insulating", "insulator", "insulated"));
	private static final String[] SUFFIXES = {"_source", "_level", "_power", "ness", "ity", "ised", "ized", "ic", "ed",
			"ive", "ous", "al", "ing", "er", "y", "s"};

	private TraitNames() {
	}

	/** The existing trait {@code name} most likely duplicates, or null when it reads as genuinely new. */
	public static String nearDuplicate(String name, Collection<String> existing) {
		String stem = stem(name);
		for (String other : existing) {
			if (other.equals(name)) continue;
			if (synonyms(name, other)) return other;
			String otherStem = stem(other);
			if (stem.equals(otherStem)) return other;
			if (stem.length() >= 4 && otherStem.length() >= 4
					&& (stem.startsWith(otherStem) || otherStem.startsWith(stem))) return other;
			int limit = Math.min(name.length(), other.length()) >= 6 ? 2 : 1;
			if (distance(name, other) <= limit) return other;
		}
		return null;
	}

	/** The existing trait closest to {@code name} for "did you mean" messages, or null. */
	public static String closest(String name, Collection<String> existing) {
		String near = nearDuplicate(name, existing);
		if (near != null) return near;
		String best = null;
		int bestDistance = Integer.MAX_VALUE;
		for (String other : existing) {
			int distance = distance(name, other);
			if (distance < bestDistance) {
				best = other;
				bestDistance = distance;
			}
		}
		return best != null && bestDistance <= Math.max(2, name.length() / 3) ? best : null;
	}

	static boolean synonyms(String left, String right) {
		for (Set<String> group : SYNONYMS) if (group.contains(left) && group.contains(right)) return true;
		return false;
	}

	static String stem(String name) {
		String stem = name.toLowerCase(Locale.ROOT).replace("-", "_");
		boolean changed = true;
		while (changed && stem.length() > 4) {
			changed = false;
			for (String suffix : SUFFIXES) {
				if (stem.endsWith(suffix) && stem.length() - suffix.length() >= 3) {
					stem = stem.substring(0, stem.length() - suffix.length());
					changed = true;
					break;
				}
			}
		}
		return stem.replace("_", "");
	}

	static int distance(String left, String right) {
		int[] previous = new int[right.length() + 1];
		int[] current = new int[right.length() + 1];
		for (int j = 0; j <= right.length(); j++) previous[j] = j;
		for (int i = 1; i <= left.length(); i++) {
			current[0] = i;
			for (int j = 1; j <= right.length(); j++) {
				int cost = left.charAt(i - 1) == right.charAt(j - 1) ? 0 : 1;
				current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
			}
			int[] swap = previous;
			previous = current;
			current = swap;
		}
		return previous[right.length()];
	}
}
