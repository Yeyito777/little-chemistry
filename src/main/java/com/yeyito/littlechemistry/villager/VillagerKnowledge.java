package com.yeyito.littlechemistry.villager;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which of the world's inventions a villager has heard of: the ones that fit its trade first (a toolsmith knows the
 * new pickaxes), then a couple of others picked by its seed, each as one short line. Keeps the persona small: at most
 * {@link #ENTRIES} lines (more for librarians). Pure.
 */
public final class VillagerKnowledge {
	public static final int ENTRIES = 6;
	public static final int LIBRARIAN_ENTRIES = 10;
	private static final int DESCRIPTION = 80;

	/** One invention as the villager sees it; {@code tags} like tool, weapon, armor, food, block, creature, potion. */
	public record Invention(String id, String name, String kind, String description, Set<String> tags) {
	}

	private static final Map<String, Set<String>> INTERESTS = Map.ofEntries(
			Map.entry("toolsmith", Set.of("tool", "workstation")),
			Map.entry("weaponsmith", Set.of("weapon", "bow")),
			Map.entry("armorer", Set.of("armor")),
			Map.entry("farmer", Set.of("food", "plant")),
			Map.entry("butcher", Set.of("food", "creature")),
			Map.entry("fisherman", Set.of("food", "fluid", "water")),
			Map.entry("fletcher", Set.of("bow", "weapon")),
			Map.entry("leatherworker", Set.of("armor", "storage")),
			Map.entry("librarian", Set.of("enchantment", "potion", "workstation")),
			Map.entry("cartographer", Set.of("worldgen", "creature", "block")),
			Map.entry("cleric", Set.of("potion", "enchantment")),
			Map.entry("mason", Set.of("block")),
			Map.entry("shepherd", Set.of("block", "creature")),
			Map.entry("wanderer", Set.of("creature", "worldgen", "food")));

	private VillagerKnowledge() {
	}

	/** Lines for the inventions this villager has heard of. */
	public static List<String> pick(List<Invention> inventions, String profession, long seed) {
		if (inventions.isEmpty() || profession.equals("nitwit")) return List.of();
		Set<String> interests = INTERESTS.getOrDefault(profession, Set.of());
		int limit = profession.equals("librarian") ? LIBRARIAN_ENTRIES : profession.equals("none") ? 3 : ENTRIES;
		int relevantLimit = Math.max(1, limit - 2);
		List<Invention> relevant = new ArrayList<>();
		List<Invention> other = new ArrayList<>();
		for (Invention invention : inventions) {
			boolean fits = invention.tags().stream().anyMatch(interests::contains);
			(fits ? relevant : other).add(invention);
		}
		Comparator<Invention> bySeed = Comparator.comparingLong(invention -> mix(seed ^ invention.id().hashCode()));
		relevant.sort(bySeed);
		other.sort(bySeed);
		List<Invention> chosen = new ArrayList<>(relevant.subList(0, Math.min(relevantLimit, relevant.size())));
		for (Invention invention : other) {
			if (chosen.size() >= limit) break;
			chosen.add(invention);
		}
		for (Invention invention : relevant.subList(Math.min(relevantLimit, relevant.size()), relevant.size())) {
			if (chosen.size() >= limit) break;
			chosen.add(invention);
		}
		List<String> lines = new ArrayList<>();
		for (Invention invention : chosen) lines.add(line(invention));
		return lines;
	}

	static String line(Invention invention) {
		String description = invention.description() == null ? "" : invention.description().strip().replaceAll("\\s+", " ");
		if (description.length() > DESCRIPTION) description = description.substring(0, DESCRIPTION - 1).strip() + "…";
		return invention.name() + " (" + invention.id() + ", " + invention.kind() + ")" + (description.isEmpty() ? ""
				: ": " + description);
	}

	private static long mix(long value) {
		value ^= value >>> 33;
		value *= 0xff51afd7ed558ccdL;
		value ^= value >>> 33;
		return value;
	}
}
