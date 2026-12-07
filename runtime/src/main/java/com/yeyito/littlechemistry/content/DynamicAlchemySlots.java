package com.yeyito.littlechemistry.content;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Assigns invented effects and potions to the fixed pools of registered carriers. Saved effect instances and potion
 * stacks name only their carrier, so a slot freed by a deletion may still be named by entities or items that were not
 * loaded at the time; never-used slots are handed out first and freed ones are reused oldest-first. The release order
 * is kept per world in {@code little-chemistry/effect-slots.txt} and {@code potion-slots.txt}.
 */
public final class DynamicAlchemySlots {
	public enum Pool {
		EFFECT(DynamicEffectSpec.SLOTS, "effect-slots.txt"),
		POTION(DynamicPotionSpec.SLOTS, "potion-slots.txt");

		private final int size;
		private final String file;

		Pool(int size, String file) {
			this.size = size;
			this.file = file;
		}

		public int size() {
			return size;
		}

		public String file() {
			return file;
		}
	}

	private DynamicAlchemySlots() {
	}

	public static Set<Integer> used(Collection<DynamicContentDefinition> definitions, Pool pool) {
		Set<Integer> used = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			DynamicAlchemy alchemy = definition.alchemy();
			if (alchemy == null) continue;
			if (pool == Pool.EFFECT) for (DynamicEffectSpec effect : alchemy.effects()) used.add(effect.slot());
			else for (DynamicPotionSpec potion : alchemy.potions()) used.add(potion.slot());
		}
		return used;
	}

	/** {@code count} slots for new carriers, or null when the pool cannot hold them. */
	public static List<Integer> choose(Collection<DynamicContentDefinition> definitions, Pool pool, List<Integer> released,
			int count) {
		Set<Integer> taken = used(definitions, pool);
		Set<Integer> releasedSet = new HashSet<>(released);
		List<Integer> result = new ArrayList<>();
		for (int slot = 0; slot < pool.size() && result.size() < count; slot++) {
			if (!taken.contains(slot) && !releasedSet.contains(slot)) result.add(slot);
		}
		for (int slot : released) {
			if (result.size() >= count) break;
			if (!taken.contains(slot) && !result.contains(slot)) result.add(slot);
		}
		return result.size() == count ? result : null;
	}

	public static int free(Collection<DynamicContentDefinition> definitions, Pool pool) {
		return pool.size() - used(definitions, pool).size();
	}

	/**
	 * Rejects a catalog in which two carriers share a slot or two definitions share an effect or potion id, since ids are
	 * world-wide names.
	 */
	public static void validateCatalog(Collection<DynamicContentDefinition> definitions) {
		Set<Integer> effectSlots = new HashSet<>();
		Set<Integer> potionSlots = new HashSet<>();
		Map<String, String> effectIds = new HashMap<>();
		Map<String, String> potionIds = new HashMap<>();
		for (DynamicContentDefinition definition : definitions) {
			DynamicAlchemy alchemy = definition.alchemy();
			if (alchemy == null) continue;
			for (DynamicEffectSpec effect : alchemy.effects()) {
				if (!effectSlots.add(effect.slot())) {
					throw new IllegalArgumentException("Two generated effects share carrier slot " + effect.slot());
				}
				String owner = effectIds.putIfAbsent(effect.id(), definition.name());
				if (owner != null) {
					throw new IllegalArgumentException("Effect id '" + effect.id() + "' is defined by both " + owner
							+ " and " + definition.name());
				}
			}
			for (DynamicPotionSpec potion : alchemy.potions()) {
				if (!potionSlots.add(potion.slot())) {
					throw new IllegalArgumentException("Two generated potions share carrier slot " + potion.slot());
				}
				String owner = potionIds.putIfAbsent(potion.id(), definition.name());
				if (owner != null) {
					throw new IllegalArgumentException("Potion id '" + potion.id() + "' is defined by both " + owner
							+ " and " + definition.name());
				}
			}
		}
	}

	/** Slots of {@code definition} in {@code pool}. */
	public static List<Integer> slots(DynamicContentDefinition definition, Pool pool) {
		List<Integer> slots = new ArrayList<>();
		DynamicAlchemy alchemy = definition.alchemy();
		if (alchemy == null) return slots;
		if (pool == Pool.EFFECT) for (DynamicEffectSpec effect : alchemy.effects()) slots.add(effect.slot());
		else for (DynamicPotionSpec potion : alchemy.potions()) slots.add(potion.slot());
		return slots;
	}

	public static List<Integer> readReleased(Path file, Pool pool) {
		List<Integer> released = new ArrayList<>();
		try {
			if (!Files.isRegularFile(file)) return released;
			for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
				String value = line.strip();
				if (value.isEmpty()) continue;
				int slot = Integer.parseInt(value);
				if (slot >= 0 && slot < pool.size() && !released.contains(slot)) released.add(slot);
			}
		} catch (IOException | NumberFormatException ignored) {
			// A lost release order only weakens the reuse preference; the catalog stays authoritative.
		}
		return released;
	}

	public static void writeReleased(Path file, List<Integer> released) throws IOException {
		StringBuilder text = new StringBuilder();
		for (int slot : released) text.append(slot).append('\n');
		Files.createDirectories(file.getParent());
		Files.writeString(file, text, StandardCharsets.UTF_8);
	}

	/** Records freed slots as the newest releases. */
	public static List<Integer> release(List<Integer> released, Collection<Integer> freed) {
		List<Integer> result = new ArrayList<>(released);
		for (int slot : freed) {
			result.remove(Integer.valueOf(slot));
			result.add(slot);
		}
		return result;
	}
}
