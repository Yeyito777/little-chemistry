package com.yeyito.littlechemistry.content;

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
 * Assigns generated fluids to the fixed pool of registered fluid carriers. Placed fluid blocks name only their carrier,
 * so a slot freed by a deletion may still have blocks in chunks that were not loaded at the time; never-used slots are
 * therefore handed out first and freed slots are reused oldest-first. The release order is kept per world in
 * {@code little-chemistry/fluid-slots.txt}.
 */
public final class DynamicFluidSlots {
	private DynamicFluidSlots() {
	}

	/** The slot for a new fluid, or -1 when every carrier is bound. */
	public static int choose(Collection<DynamicContentDefinition> definitions, List<Integer> released) {
		Set<Integer> used = used(definitions);
		Set<Integer> releasedSet = new HashSet<>(released);
		for (int slot = 0; slot < DynamicFluidSpec.SLOTS; slot++) {
			if (!used.contains(slot) && !releasedSet.contains(slot)) return slot;
		}
		for (int slot : released) {
			if (!used.contains(slot)) return slot;
		}
		return -1;
	}

	public static Set<Integer> used(Collection<DynamicContentDefinition> definitions) {
		Set<Integer> used = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			if (definition.fluid() != null) used.add(definition.fluid().slot());
		}
		return used;
	}

	/** Rejects a catalog in which two fluids share one carrier. */
	public static void validateCatalog(Collection<DynamicContentDefinition> definitions) {
		Set<Integer> seen = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			if (definition.fluid() != null && !seen.add(definition.fluid().slot())) {
				throw new IllegalArgumentException("Two generated fluids share carrier slot " + definition.fluid().slot());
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
				if (slot >= 0 && slot < DynamicFluidSpec.SLOTS && !released.contains(slot)) released.add(slot);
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

	/** Records freed slots as the newest releases. */
	static List<Integer> release(List<Integer> released, Collection<Integer> freed) {
		List<Integer> result = new ArrayList<>(released);
		for (int slot : freed) {
			result.remove(Integer.valueOf(slot));
			result.add(slot);
		}
		return result;
	}
}
