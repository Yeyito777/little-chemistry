package com.yeyito.littlechemistry.enchantment;

import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicEnchantmentSpec;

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
 * Assigns generated enchantments to the fixed pool of datapack-registered enchantment carriers. Item stacks name only
 * the carrier, so a slot freed by a deletion may still sit on items in unloaded chunks; never-used slots are therefore
 * handed out first and freed slots are reused oldest-first. The release order is kept per world in
 * {@code little-chemistry/enchantment-slots.txt}.
 */
public final class DynamicEnchantmentSlots {
	private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger(com.yeyito.littlechemistry.LittleChemistry.MOD_ID);
	public static final String FILE = "enchantment-slots.txt";

	private DynamicEnchantmentSlots() {
	}

	/** The slot for a new enchantment, or -1 when every carrier is bound. */
	public static int choose(Collection<DynamicContentDefinition> definitions, List<Integer> released) {
		Set<Integer> used = used(definitions);
		Set<Integer> releasedSet = new HashSet<>(released);
		for (int slot = 0; slot < DynamicEnchantmentSpec.SLOTS; slot++) {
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
			if (definition.enchantment() != null) used.add(definition.enchantment().slot());
		}
		return used;
	}

	public static int free(Collection<DynamicContentDefinition> definitions) {
		return DynamicEnchantmentSpec.SLOTS - used(definitions).size();
	}

	/** Binds a new enchantment to a free carrier (never-used carriers first); null passes through. */
	public static DynamicEnchantmentSpec assign(Collection<DynamicContentDefinition> definitions, Path file,
			DynamicEnchantmentSpec enchantment) throws IOException {
		if (enchantment == null) return null;
		List<Integer> released = readReleased(file);
		int slot = choose(definitions, released);
		if (slot < 0) {
			throw new IllegalArgumentException("This world already has " + DynamicEnchantmentSpec.SLOTS
					+ " generated enchantments; delete one before inventing another");
		}
		if (released.remove(Integer.valueOf(slot))) writeReleased(file, released);
		return enchantment.withSlot(slot);
	}

	/** Records freed slots as the newest releases. */
	public static void released(Path file, Collection<Integer> freed) {
		try {
			writeReleased(file, release(readReleased(file), freed));
		} catch (IOException error) {
			LOGGER.warn("Could not record freed enchantment carriers", error);
		}
	}

	/** Rejects a catalog in which two enchantments share one carrier. */
	public static void validateCatalog(Collection<DynamicContentDefinition> definitions) {
		Set<Integer> seen = new HashSet<>();
		for (DynamicContentDefinition definition : definitions) {
			if (definition.enchantment() != null && !seen.add(definition.enchantment().slot())) {
				throw new IllegalArgumentException("Two generated enchantments share carrier slot "
						+ definition.enchantment().slot());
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
				if (slot >= 0 && slot < DynamicEnchantmentSpec.SLOTS && !released.contains(slot)) released.add(slot);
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

	static List<Integer> release(List<Integer> released, Collection<Integer> freed) {
		List<Integer> result = new ArrayList<>(released);
		for (int slot : freed) {
			result.remove(Integer.valueOf(slot));
			result.add(slot);
		}
		return result;
	}
}
