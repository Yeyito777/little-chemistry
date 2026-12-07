package com.yeyito.littlechemistry.plain;

import com.yeyito.littlechemistry.content.DynamicBlockProperties;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicPlainBlock;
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
 * Assigns plain blocks to carriers. A definition regenerated under the same name (a fix or edit) keeps its carrier,
 * so the blocks already placed stay; never-used carriers are handed out next, then freed ones oldest-first, recorded
 * per world in {@code little-chemistry/plain-slots.txt} (one freed slot number per line).
 */
public final class PlainSlots {
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("little_chemistry/plain");
	public static final String FILE = "plain-slots.txt";

	private PlainSlots() {
	}

	/** The block with its plain form bound to a carrier, or unchanged when it is not plain. */
	public static @Nullable DynamicBlockProperties assign(String name, @Nullable DynamicBlockProperties block,
			Collection<DynamicContentDefinition> definitions, @Nullable Path releasedFile) throws IOException {
		DynamicPlainBlock plain = block == null ? null : block.plain();
		if (plain == null) return block;
		List<Integer> released = releasedFile == null ? List.of() : readReleased(releasedFile);
		int slot = choose(name, definitions, released);
		if (slot < 0) {
			throw new IllegalArgumentException("This world already has " + PlainBlocks.SLOTS
					+ " plain blocks; delete one before inventing another");
		}
		if (releasedFile != null && released.contains(slot)) {
			List<Integer> rest = new ArrayList<>(released);
			rest.remove(Integer.valueOf(slot));
			writeReleased(releasedFile, rest);
		}
		return block.withPlain(plain.withSlot(slot));
	}

	static int choose(String name, Collection<DynamicContentDefinition> definitions, List<Integer> released) {
		Set<Integer> used = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			int slot = slot(definition);
			if (slot < 0) continue;
			if (definition.name().equals(name)) return slot;
			used.add(slot);
		}
		Set<Integer> freed = new HashSet<>(released);
		for (int slot = 0; slot < PlainBlocks.SLOTS; slot++) {
			if (!used.contains(slot) && !freed.contains(slot)) return slot;
		}
		for (int slot : released) if (!used.contains(slot) && slot < PlainBlocks.SLOTS) return slot;
		return -1;
	}

	static int slot(DynamicContentDefinition definition) {
		DynamicPlainBlock plain = definition.block() == null ? null : definition.block().plain();
		return plain == null ? -1 : plain.slot();
	}

	/** Free carriers left. */
	public static int free(Collection<DynamicContentDefinition> definitions) {
		int used = 0;
		for (DynamicContentDefinition definition : definitions) if (slot(definition) >= 0) used++;
		return PlainBlocks.SLOTS - used;
	}

	/** Rejects a catalog in which two plain blocks share one carrier, or a plain block lacks one. */
	public static void validateCatalog(Collection<DynamicContentDefinition> definitions) {
		Set<Integer> seen = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			DynamicPlainBlock plain = definition.block() == null ? null : definition.block().plain();
			if (plain == null) continue;
			if (plain.slot() < 0) throw new IllegalArgumentException("Plain block " + definition.name() + " has no carrier");
			if (!seen.add(plain.slot())) {
				throw new IllegalArgumentException("Two plain blocks share carrier " + plain.slot());
			}
		}
	}

	/** Records the carriers of deleted definitions as the newest releases. */
	public static void release(Path file, Collection<DynamicContentDefinition> definitions, Set<String> removed) {
		List<Integer> released = readReleased(file);
		boolean changed = false;
		for (DynamicContentDefinition definition : definitions) {
			int slot = slot(definition);
			if (slot < 0 || !removed.contains(definition.name())) continue;
			released.remove(Integer.valueOf(slot));
			released.add(slot);
			changed = true;
		}
		if (!changed) return;
		try {
			writeReleased(file, released);
		} catch (IOException error) {
			LOGGER.warn("Could not record freed plain block carriers", error);
		}
	}

	static List<Integer> readReleased(Path file) {
		List<Integer> released = new ArrayList<>();
		try {
			if (!Files.isRegularFile(file)) return released;
			for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
				String text = line.strip();
				if (text.isEmpty()) continue;
				int slot = Integer.parseInt(text);
				if (slot >= 0 && !released.contains(slot)) released.add(slot);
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
