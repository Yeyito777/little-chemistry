package com.yeyito.littlechemistry.art;

import com.yeyito.littlechemistry.content.DynamicContentDefinition;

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
 * Assigns invented paintings and banner patterns to the fixed pools of datapack carriers. Painting entities and banner
 * layers name only their carrier, so a slot freed by a deletion may still be named in unloaded chunks; never-used slots
 * are handed out first and freed ones are reused oldest-first. The release order is kept per world in
 * {@code little-chemistry/painting-slots.txt} and {@code pattern-slots.txt}.
 */
public final class DynamicArtSlots {
	public enum Pool {
		PAINTING(DynamicPaintingSpec.SLOTS, "painting-slots.txt"),
		PATTERN(DynamicBannerPatternSpec.SLOTS, "pattern-slots.txt");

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

	private DynamicArtSlots() {
	}

	/** Slots of {@code definition} in {@code pool}. */
	public static List<Integer> slots(DynamicContentDefinition definition, Pool pool) {
		return slots(definition.art(), pool);
	}

	static List<Integer> slots(DynamicArtSpec art, Pool pool) {
		List<Integer> slots = new ArrayList<>();
		if (art == null) return slots;
		if (pool == Pool.PAINTING) for (DynamicPaintingSpec painting : art.paintings()) slots.add(painting.slot());
		else for (DynamicBannerPatternSpec pattern : art.patterns()) slots.add(pattern.slot());
		return slots;
	}

	public static Set<Integer> used(Collection<DynamicContentDefinition> definitions, Pool pool) {
		Set<Integer> used = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) used.addAll(slots(definition, pool));
		return used;
	}

	public static int free(Collection<DynamicContentDefinition> definitions, Pool pool) {
		return pool.size() - used(definitions, pool).size();
	}

	/** {@code count} slots for new carriers, or null when the pool cannot hold them. */
	static List<Integer> choose(Set<Integer> taken, Pool pool, List<Integer> released, int count) {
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

	/** Binds new paintings and patterns to free carriers (never-used first); null and empty pass through as null. */
	public static DynamicArtSpec assign(Collection<DynamicContentDefinition> definitions, Path dataDirectory,
			DynamicArtSpec art) throws IOException {
		if (art == null || art.isEmpty()) return null;
		List<Integer> paintings = take(definitions, dataDirectory, Pool.PAINTING, art.paintings().size());
		List<Integer> patterns = take(definitions, dataDirectory, Pool.PATTERN, art.patterns().size());
		return art.withSlots(paintings, patterns);
	}

	/** The carriers {@link #assign} would choose when no released list reorders them; nothing is written. */
	public static DynamicArtSpec assignDryRun(Collection<DynamicContentDefinition> definitions, DynamicArtSpec art) {
		if (art == null || art.isEmpty()) return null;
		return art.withSlots(dryRun(definitions, Pool.PAINTING, art.paintings().size()),
				dryRun(definitions, Pool.PATTERN, art.patterns().size()));
	}

	private static List<Integer> dryRun(Collection<DynamicContentDefinition> definitions, Pool pool, int count) {
		if (count == 0) return List.of();
		List<Integer> slots = choose(used(definitions, pool), pool, List.of(), count);
		if (slots == null) throw new IllegalArgumentException(full(pool, count));
		return slots;
	}

	private static String full(Pool pool, int count) {
		return "This world has no " + count + " free generated " + (pool == Pool.PAINTING ? "painting" : "banner pattern")
				+ " carriers (of " + pool.size() + "); delete some before inventing more";
	}

	private static List<Integer> take(Collection<DynamicContentDefinition> definitions, Path dataDirectory, Pool pool,
			int count) throws IOException {
		if (count == 0) return List.of();
		Path file = dataDirectory.resolve(pool.file());
		List<Integer> released = readReleased(file, pool);
		List<Integer> slots = choose(used(definitions, pool), pool, released, count);
		if (slots == null) throw new IllegalArgumentException(full(pool, count));
		if (released.removeAll(slots)) writeReleased(file, released);
		return slots;
	}

	/** Records a deleted definition's slots as the newest releases. */
	public static void release(Path dataDirectory, DynamicContentDefinition definition) {
		for (Pool pool : Pool.values()) {
			List<Integer> freed = slots(definition, pool);
			if (freed.isEmpty()) continue;
			Path file = dataDirectory.resolve(pool.file());
			List<Integer> released = readReleased(file, pool);
			for (int slot : freed) {
				released.remove(Integer.valueOf(slot));
				released.add(slot);
			}
			try {
				writeReleased(file, released);
			} catch (IOException error) {
				org.slf4j.LoggerFactory.getLogger("little_chemistry").warn("Could not record freed {} carriers", pool, error);
			}
		}
	}

	/** Rejects a catalog in which two carriers share a slot or two definitions share a painting or pattern id. */
	public static void validateCatalog(Collection<DynamicContentDefinition> definitions) {
		for (Pool pool : Pool.values()) {
			Set<Integer> slots = new HashSet<>();
			Map<String, String> ids = new HashMap<>();
			for (DynamicContentDefinition definition : definitions) {
				DynamicArtSpec art = definition.art();
				if (art == null) continue;
				List<String> owned = new ArrayList<>();
				if (pool == Pool.PAINTING) art.paintings().forEach(painting -> owned.add(painting.id()));
				else art.patterns().forEach(pattern -> owned.add(pattern.id()));
				for (int slot : slots(art, pool)) {
					if (slot < 0) throw new IllegalArgumentException("A committed " + pool + " needs its carrier slot");
					if (!slots.add(slot)) throw new IllegalArgumentException("Two generated " + pool + "s share carrier slot " + slot);
				}
				for (String id : owned) {
					String owner = ids.putIfAbsent(id, definition.name());
					if (owner != null) {
						throw new IllegalArgumentException(pool + " id '" + id + "' is defined by both " + owner + " and "
								+ definition.name());
					}
				}
			}
		}
	}

	static List<Integer> readReleased(Path file, Pool pool) {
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

	static void writeReleased(Path file, List<Integer> released) throws IOException {
		StringBuilder text = new StringBuilder();
		for (int slot : released) text.append(slot).append('\n');
		Files.createDirectories(file.getParent());
		Files.writeString(file, text, StandardCharsets.UTF_8);
	}
}
