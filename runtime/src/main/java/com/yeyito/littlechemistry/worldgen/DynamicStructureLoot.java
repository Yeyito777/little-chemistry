package com.yeyito.littlechemistry.worldgen;

import com.yeyito.littlechemistry.content.ValidationProblems;

/**
 * One roll of a structure container's contents.
 *
 * @param item   an item id ({@code minecraft:emerald}), {@code self} (this definition's item, block, or spawner), or
 *               {@code content:<name>} (another generated content)
 * @param min    fewest items when the roll succeeds (1-64)
 * @param max    most items (min-64)
 * @param chance 0-1 chance the roll adds anything
 */
public record DynamicStructureLoot(String item, int min, int max, float chance) {
	public DynamicStructureLoot {
		item = DynamicWorldgenText.contentRef(item, "loot item");
		if (item.contains("[")) ValidationProblems.report("Loot items have no block-state properties: " + item);
		if (min < 1 || max > 64 || min > max) ValidationProblems.report("Loot counts must satisfy 1 <= min <= max <= 64");
		if (!(chance > 0F && chance <= 1F)) ValidationProblems.report("Loot chance must be in (0, 1]");
	}

	public static DynamicStructureLoot of(String item, int min, int max, float chance) {
		return new DynamicStructureLoot(item, min, max, chance);
	}
}
