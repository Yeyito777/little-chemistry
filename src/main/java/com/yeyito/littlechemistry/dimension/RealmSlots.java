package com.yeyito.littlechemistry.dimension;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Assigns realms to the fixed pool of carriers: open-sky realms to slots below {@link DynamicDimensionSpec#SKY_SLOTS},
 * enclosed ones above. Portals and loaded clients name only the carrier, so never-used slots are handed out first and
 * freed slots are reused oldest-first ({@code little-chemistry/realm-slots.txt}).
 */
public final class RealmSlots {
	public static final String FILE = "realm-slots.txt";

	private RealmSlots() {
	}

	public static Set<Integer> used(Collection<DynamicContentDefinition> definitions) {
		Set<Integer> used = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			DynamicDimensionSpec spec = RealmDefinitions.spec(definition);
			if (spec != null && spec.slot() >= 0) used.add(spec.slot());
		}
		return used;
	}

	/** The slot for a new realm, or -1 when its pool is full. */
	public static int choose(Collection<DynamicContentDefinition> definitions, boolean openSky, List<Integer> released) {
		Set<Integer> used = used(definitions);
		int from = openSky ? 0 : DynamicDimensionSpec.SKY_SLOTS;
		int to = openSky ? DynamicDimensionSpec.SKY_SLOTS : DynamicDimensionSpec.SLOTS;
		for (int slot = from; slot < to; slot++) {
			if (!used.contains(slot) && !released.contains(slot)) return slot;
		}
		for (int slot : released) {
			if (slot >= from && slot < to && !used.contains(slot)) return slot;
		}
		return -1;
	}

	public static String full(boolean openSky) {
		return "This world already has " + (openSky ? DynamicDimensionSpec.SKY_SLOTS
				: DynamicDimensionSpec.SLOTS - DynamicDimensionSpec.SKY_SLOTS) + (openSky ? " open-sky" : " enclosed")
				+ " realms; delete one before inventing another";
	}

	/** Binds a spec to a slot for a commit, consuming released slots oldest-first. */
	public static DynamicDimensionSpec assign(DynamicDimensionSpec spec, Collection<DynamicContentDefinition> definitions,
			Path file) throws IOException {
		if (spec == null) return null;
		List<Integer> released = readReleased(file);
		int slot = choose(definitions, spec.openSky(), released);
		if (slot < 0) throw new IllegalArgumentException(full(spec.openSky()));
		if (released.remove(Integer.valueOf(slot))) writeReleased(file, released);
		return spec.withSlot(slot);
	}

	/** Records the slots of deleted realms as the newest releases. */
	public static void release(Path file, Collection<DynamicContentDefinition> definitions, Set<String> removed) {
		List<Integer> freed = new ArrayList<>();
		for (DynamicContentDefinition definition : definitions) {
			DynamicDimensionSpec spec = RealmDefinitions.spec(definition);
			if (spec != null && removed.contains(definition.name())) freed.add(spec.slot());
		}
		if (freed.isEmpty()) return;
		List<Integer> released = readReleased(file);
		for (int slot : freed) {
			released.remove(Integer.valueOf(slot));
			released.add(slot);
		}
		try {
			writeReleased(file, released);
		} catch (IOException error) {
			com.yeyito.littlechemistry.LittleChemistry.LOGGER.warn("Could not record freed realm carriers", error);
		}
	}

	/** Rejects a catalog in which two realms share one carrier. */
	public static void validateCatalog(Collection<DynamicContentDefinition> definitions) {
		Set<Integer> seen = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			DynamicDimensionSpec spec = RealmDefinitions.spec(definition);
			if (spec != null && !seen.add(spec.slot())) {
				throw new IllegalArgumentException("Two realms share carrier slot " + spec.slot());
			}
		}
	}

	static List<Integer> readReleased(Path file) {
		List<Integer> released = new ArrayList<>();
		try {
			if (!Files.isRegularFile(file)) return released;
			for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
				String value = line.strip();
				if (value.isEmpty()) continue;
				int slot = Integer.parseInt(value);
				if (slot >= 0 && slot < DynamicDimensionSpec.SLOTS && !released.contains(slot)) released.add(slot);
			}
		} catch (IOException | NumberFormatException ignored) {
			// A lost release order only weakens the reuse preference; the catalog stays authoritative.
		}
		return released;
	}

	static void writeReleased(Path file, List<Integer> released) throws IOException {
		StringBuilder text = new StringBuilder();
		for (int slot : released) text.append(slot).append('\n');
		Files.createDirectories(file.getParent());
		Files.writeString(file, text, StandardCharsets.UTF_8);
	}
}
