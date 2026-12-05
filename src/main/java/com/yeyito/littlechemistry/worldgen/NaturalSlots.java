package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentType;
import org.jspecify.annotations.Nullable;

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
 * Assigns natural blocks to the fixed pools of natural-form carriers. Placed natural blocks name only their carrier, so
 * a slot freed by a deletion may still have blocks in chunks that were not loaded then (they clean themselves up when
 * loaded); never-used slots are handed out first and freed ones are reused oldest-first, recorded per world in
 * {@code little-chemistry/natural-slots.txt} as {@code cube 3} / {@code plant 5} lines.
 */
public final class NaturalSlots {
	private NaturalSlots() {
	}

	public static @Nullable NaturalPool pool(DynamicContentDefinition definition) {
		return definition.worldgen() == null || definition.worldgen().slot() < 0 ? null
				: DynamicWorldgenSpec.poolFor(definition.block(), definition.workstation() != null || definition.storage() != null);
	}

	/** The spec with its carrier slot, or unchanged when it needs none; throws when the pool is full. */
	public static @Nullable DynamicWorldgenSpec assign(@Nullable DynamicWorldgenSpec spec, DynamicContentType type,
			@Nullable DynamicBlockProperties block, boolean workstationOrStorage,
			Collection<DynamicContentDefinition> definitions, Path releasedFile) throws IOException {
		if (spec == null || spec.isEmpty()) return null;
		if (!spec.needsSlot(type, block, workstationOrStorage)) return spec.withSlot(-1);
		NaturalPool pool = DynamicWorldgenSpec.poolFor(block, workstationOrStorage);
		List<Released> released = readReleased(releasedFile);
		int slot = choose(pool, definitions, released);
		if (slot < 0) {
			throw new IllegalArgumentException("This world already has " + DynamicWorldgenSpec.SLOTS + " natural "
					+ (pool == NaturalPool.CUBE ? "full-cube" : "plant") + " blocks; delete one before inventing another");
		}
		if (released.remove(new Released(pool, slot))) writeReleased(releasedFile, released);
		return spec.withSlot(slot);
	}

	/** Free carriers left in a pool. */
	public static int free(NaturalPool pool, Collection<DynamicContentDefinition> definitions) {
		return DynamicWorldgenSpec.SLOTS - used(pool, definitions).size();
	}

	static int choose(NaturalPool pool, Collection<DynamicContentDefinition> definitions, List<Released> released) {
		Set<Integer> used = used(pool, definitions);
		Set<Integer> releasedSlots = new HashSet<>();
		for (Released entry : released) if (entry.pool() == pool) releasedSlots.add(entry.slot());
		for (int slot = 0; slot < DynamicWorldgenSpec.SLOTS; slot++) {
			if (!used.contains(slot) && !releasedSlots.contains(slot)) return slot;
		}
		for (Released entry : released) {
			if (entry.pool() == pool && !used.contains(entry.slot())) return entry.slot();
		}
		return -1;
	}

	static Set<Integer> used(NaturalPool pool, Collection<DynamicContentDefinition> definitions) {
		Set<Integer> used = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			if (pool(definition) == pool) used.add(definition.worldgen().slot());
		}
		return used;
	}

	/** Rejects a catalog in which two natural blocks share one carrier. */
	public static void validateCatalog(Collection<DynamicContentDefinition> definitions) {
		Set<String> seen = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			NaturalPool pool = pool(definition);
			if (pool != null && !seen.add(pool + ":" + definition.worldgen().slot())) {
				throw new IllegalArgumentException("Two natural blocks share carrier " + pool + " " + definition.worldgen().slot());
			}
		}
	}

	/** Records the carriers of deleted definitions as the newest releases. */
	public static void release(Path file, Collection<DynamicContentDefinition> definitions, Set<String> removed) {
		List<Released> released = readReleased(file);
		boolean changed = false;
		for (DynamicContentDefinition definition : definitions) {
			NaturalPool pool = pool(definition);
			if (pool == null || !removed.contains(definition.name())) continue;
			Released entry = new Released(pool, definition.worldgen().slot());
			released.remove(entry);
			released.add(entry);
			changed = true;
		}
		if (!changed) return;
		try {
			writeReleased(file, released);
		} catch (IOException error) {
			LittleChemistry.LOGGER.warn("Could not record freed natural block carriers", error);
		}
	}

	record Released(NaturalPool pool, int slot) {
	}

	static List<Released> readReleased(Path file) {
		List<Released> released = new ArrayList<>();
		try {
			if (!Files.isRegularFile(file)) return released;
			for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
				String[] parts = line.strip().split("\\s+");
				if (parts.length != 2) continue;
				NaturalPool pool = parts[0].equals("cube") ? NaturalPool.CUBE : parts[0].equals("plant") ? NaturalPool.PLANT : null;
				int slot = Integer.parseInt(parts[1]);
				Released entry = new Released(pool, slot);
				if (pool != null && slot >= 0 && slot < DynamicWorldgenSpec.SLOTS && !released.contains(entry)) released.add(entry);
			}
		} catch (IOException | NumberFormatException ignored) {
			// A lost release order only weakens the reuse preference; the catalog stays authoritative.
		}
		return released;
	}

	static void writeReleased(Path file, List<Released> released) throws IOException {
		StringBuilder text = new StringBuilder();
		for (Released entry : released) {
			text.append(entry.pool() == NaturalPool.CUBE ? "cube" : "plant").append(' ').append(entry.slot()).append('\n');
		}
		Files.createDirectories(file.getParent());
		Files.writeString(file, text, StandardCharsets.UTF_8);
	}
}
