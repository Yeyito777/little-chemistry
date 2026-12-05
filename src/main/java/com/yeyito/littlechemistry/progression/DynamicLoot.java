package com.yeyito.littlechemistry.progression;

import com.yeyito.littlechemistry.content.ValidationProblems;

import java.util.List;

/**
 * Adds an item to vanilla loot tables, live: every roll of a matching table after the content exists.
 * {@code table} is a loot table id ({@code minecraft:chests/simple_dungeon}, {@code minecraft:entities/zombie},
 * {@code minecraft:gameplay/fishing}, {@code minecraft:archaeology/desert_pyramid}) or a prefix ending in {@code *}
 * ({@code minecraft:chests/village/*}).
 *
 * <p>Chests, mob drops, and other multi-item tables: with probability {@code chance} each roll adds {@code min..max} of
 * the item. Single-pick tables (fishing, archaeology, piglin bartering, cat and hero gifts) give one thing, so there
 * the item replaces the roll: with probability {@code chance}, or with {@code weight} against the table's own total
 * weight (fishing: fish 85, junk 10, treasure 5).</p>
 *
 * <p>Conditions: {@code byPlayer()} (only kills by a player / chests opened by one), {@code withLootingBonus(n)}
 * (up to n extra per Looting level), {@code inBiomes(...)} (ids or #tags at the roll's position).</p>
 */
public record DynamicLoot(String table, String item, int min, int max, float chance, int weight, boolean playerOnly,
		int lootingBonus, List<String> biomes) {
	public DynamicLoot {
		table = table == null ? "" : table.strip();
		String bare = table.endsWith("*") ? table.substring(0, table.length() - 1) : table;
		if (!bare.matches("[a-z0-9_.-]+:[a-z0-9_./-]*") || bare.endsWith(":")) {
			ValidationProblems.report("Loot table '" + table + "' must be a namespaced loot table id or prefix*");
		}
		item = ProgressionText.reference(item, "Loot item", false);
		ProgressionText.range(min, 1, 64, "Loot min");
		ProgressionText.range(max, min, 64, "Loot max");
		ProgressionText.chance(chance, "Loot chance");
		ProgressionText.range(weight, 0, 1000, "Loot weight");
		ProgressionText.range(lootingBonus, 0, 8, "Loot lootingBonus");
		biomes = biomes == null ? List.of() : List.copyOf(biomes);
		for (String biome : biomes) ProgressionText.reference(biome, "Loot biome", true);
	}

	public static DynamicLoot of(String table, String item, int min, int max, float chance) {
		return new DynamicLoot(table, item, min, max, chance, 0, false, 0, List.of());
	}

	/** Single-pick tables (fishing, archaeology, ...): replaces the roll with {@code weight} against the table's total. */
	public static DynamicLoot weighted(String table, String item, int min, int max, int weight) {
		return new DynamicLoot(table, item, min, max, 1F, weight, false, 0, List.of());
	}

	/** Single-pick tables: replace the roll with this weight against the table's total instead of a chance. */
	public DynamicLoot withWeight(int value) {
		return new DynamicLoot(table, item, min, max, chance, value, playerOnly, lootingBonus, biomes);
	}

	public DynamicLoot byPlayer() {
		return new DynamicLoot(table, item, min, max, chance, weight, true, lootingBonus, biomes);
	}

	public DynamicLoot withLootingBonus(int perLevel) {
		return new DynamicLoot(table, item, min, max, chance, weight, playerOnly, perLevel, biomes);
	}

	public DynamicLoot inBiomes(String... ids) {
		return new DynamicLoot(table, item, min, max, chance, weight, playerOnly, lootingBonus, List.of(ids));
	}

	/** Whether {@code tableId} (namespace:path) is matched by this entry's id or prefix. */
	public boolean matches(String tableId) {
		return table.endsWith("*") ? tableId.startsWith(table.substring(0, table.length() - 1)) : tableId.equals(table);
	}

	/** Tables whose rolls produce one thing: the entry replaces the roll instead of adding to it. */
	public static boolean singlePick(String tableId) {
		return tableId.startsWith("minecraft:gameplay/fishing") || tableId.startsWith("minecraft:archaeology/")
				|| tableId.equals("minecraft:gameplay/piglin_bartering") || tableId.equals("minecraft:gameplay/cat_morning_gift")
				|| tableId.startsWith("minecraft:gameplay/hero_of_the_village/") || tableId.equals("minecraft:gameplay/sniffer_digging");
	}
}
