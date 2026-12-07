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
 * Assigns realms to carrier slots (one pool for every kind of realm, up to {@link DynamicDimensionSpec#SLOTS}).
 * Portals and loaded clients name only the carrier, so a slot in the pool that was never used is handed out first, then
 * freed slots oldest-first ({@code little-chemistry/realm-slots.txt}), and only then the pool grows (new carriers are
 * registered at runtime, see {@link RealmCarrierPool}).
 */
public final class RealmSlots {
	public static final String FILE = "realm-slots.txt";
	/** Slots held by realms outside the content catalog (standalone realms); set by {@link RealmStore}. */
	private static volatile java.util.function.Supplier<Set<Integer>> extraUsed = Set::of;
	/** Carrier pool size of the running server (slots below it exist without growing). */
	private static volatile int poolSize = RealmCarrierPool.DATA_SLOTS;

	private RealmSlots() {
	}

	static void setExtraUsed(java.util.function.Supplier<Set<Integer>> supplier) {
		extraUsed = supplier;
	}

	/** Carriers registered in this process (data-pack ones plus those grown at runtime). */
	public static int poolSize() {
		return poolSize;
	}

	static void setPoolSize(int size) {
		poolSize = Math.max(RealmCarrierPool.DATA_SLOTS, size);
	}

	public static Set<Integer> used(Collection<DynamicContentDefinition> definitions) {
		Set<Integer> used = new HashSet<>(extraUsed.get());
		for (DynamicContentDefinition definition : definitions) {
			DynamicDimensionSpec spec = RealmDefinitions.spec(definition);
			if (spec != null && spec.slot() >= 0) used.add(spec.slot());
		}
		return used;
	}

	/** The slot for a new realm, or -1 when the world holds {@link DynamicDimensionSpec#SLOTS} realms. */
	public static int choose(Collection<DynamicContentDefinition> definitions, List<Integer> released) {
		return choose(used(definitions), released, poolSize);
	}

	/** Compatibility: realms of either sky share the pool. */
	public static int choose(Collection<DynamicContentDefinition> definitions, boolean openSky, List<Integer> released) {
		return choose(definitions, released);
	}

	static int choose(Set<Integer> used, List<Integer> released, int pool) {
		int to = Math.min(pool, DynamicDimensionSpec.SLOTS);
		for (int slot = 0; slot < to; slot++) {
			if (!used.contains(slot) && !released.contains(slot)) return slot;
		}
		for (int slot : released) {
			if (slot >= 0 && slot < DynamicDimensionSpec.SLOTS && !used.contains(slot)) return slot;
		}
		for (int slot = to; slot < DynamicDimensionSpec.SLOTS; slot++) {
			if (!used.contains(slot)) return slot;
		}
		return -1;
	}

	public static String full() {
		return "This world already has " + DynamicDimensionSpec.SLOTS + " realms; delete one before making another";
	}

	public static String full(boolean openSky) {
		return full();
	}

	/** Binds a spec to a slot for a commit, consuming released slots oldest-first. */
	public static DynamicDimensionSpec assign(DynamicDimensionSpec spec, Collection<DynamicContentDefinition> definitions,
			Path file) throws IOException {
		if (spec == null) return null;
		List<Integer> released = readReleased(file);
		int slot = choose(definitions, released);
		if (slot < 0) throw new IllegalArgumentException(full());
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
			RealmFiles.LOGGER.warn("Could not record freed realm carriers", error);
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
