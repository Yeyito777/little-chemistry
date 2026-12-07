package com.yeyito.littlechemistry.npc;

import java.util.regex.Pattern;

/**
 * An item and a count in a talking NPC's trades and gifts. {@code item} is a registered item id
 * ({@code minecraft:bread}) or {@code little_chemistry:<name>} of generated content; {@code verify} checks it exists.
 */
public record DynamicNpcStack(String item, int count) {
	private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

	public DynamicNpcStack {
		if (item == null || item.isBlank()) throw new IllegalArgumentException("NPC trade/gift item id is required");
		item = item.strip();
		if (!item.contains(":")) item = "minecraft:" + item;
		if (!ID.matcher(item).matches()) {
			throw new IllegalArgumentException("NPC item id '" + item + "' is not a namespaced item id like minecraft:bread");
		}
		if (count < 1 || count > 64) {
			throw new IllegalArgumentException("NPC item count for " + item + " must be 1..64, was " + count);
		}
	}

	public static DynamicNpcStack of(String item, int count) {
		return new DynamicNpcStack(item, count);
	}

	/** {@code 3 minecraft:iron_ingot}. */
	public String describe() {
		return count + " " + item;
	}
}
