package com.yeyito.littlechemistry.content;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A real enchantment defined by a generated tome item. The engine binds it to one of a fixed pool of pre-registered
 * enchantment carriers ({@link #slot()}), so it joins the enchanting table, enchanted books, anvils, loot, and trades,
 * and shows its name and level in tooltips, with no datapack reload.
 *
 * <p>Start from {@link #of(String, int, List, List)} and refine with the {@code with...} methods.</p>
 *
 * <p>Item targets ({@code supportedItems}, {@code primaryItems}) are strings: a vanilla item tag
 * ({@code #minecraft:enchantable/sword}), a vanilla item ({@code minecraft:shears}), a generated item by its content name
 * ({@code little_chemistry:frost_saber}), or a generated category ({@code #little_chemistry:swords}, {@code pickaxes},
 * {@code axes}, {@code shovels}, {@code hoes}, {@code tools}, {@code bows}, {@code crossbows}, {@code helmets},
 * {@code chestplates}, {@code leggings}, {@code boots}, {@code armor}, {@code items}). Vanilla enchantable tags also cover
 * the matching generated items (a generated sword counts as {@code #minecraft:enchantable/sword}).</p>
 *
 * @param slot           engine-assigned carrier slot; -1 in generated source (the engine assigns one when it commits)
 * @param name           the enchantment's own name shown in tooltips, without a level ("Magnetism")
 * @param maxLevel       1-10
 * @param supportedItems what an anvil may put it on and enchanted-book trades/loot consider (1-16 targets)
 * @param primaryItems   what the enchanting table offers it for (empty: the same as {@code supportedItems})
 * @param weight         1-1024 relative chance among candidates (vanilla common 10, uncommon 5, rare 2, very rare 1)
 * @param minCostBase    enchanting power needed for level 1 (vanilla 1-30)
 * @param minCostPerLevel extra power per level above the first
 * @param maxCostBase    highest power that still rolls level 1 (must be at least minCostBase)
 * @param maxCostPerLevel extra per level above the first
 * @param anvilCost      experience-level multiplier when applied on an anvil (vanilla 1-8; halved from books)
 * @param slots          equipment slot groups where its effects and hooks are active: mainhand, offhand, hand, head,
 *                       chest, legs, feet, armor, body, saddle, any
 * @param treasure       never from the enchanting table (like Mending); still from loot, trades, and books
 * @param curse          a curse: red name, kept by the grindstone
 * @param enchantingTable offered by the enchanting table (ignored for treasure)
 * @param tradeable      on librarian enchanted books
 * @param randomLoot     on randomly enchanted loot (chests, fishing)
 * @param exclusiveWith  enchantments it cannot share an item with: vanilla ids ({@code minecraft:mending}), enchantment
 *                       tags ({@code #minecraft:exclusive_set/damage}), or another generated tome's content name
 *                       ({@code little_chemistry:tome_of_frost})
 * @param tags           extra existing enchantment tags it joins, e.g. {@code minecraft:smelts_loot},
 *                       {@code minecraft:prevents_ice_melting}, {@code minecraft:exclusive_set/damage}
 * @param effects        vanilla enchantment {@code effects} JSON object (the datapack format), "{}" for none
 * @param bookLevel      level stored in the tome itself (1-maxLevel)
 */
public record DynamicEnchantmentSpec(
		int slot,
		String name,
		int maxLevel,
		List<String> supportedItems,
		List<String> primaryItems,
		int weight,
		int minCostBase,
		int minCostPerLevel,
		int maxCostBase,
		int maxCostPerLevel,
		int anvilCost,
		List<String> slots,
		boolean treasure,
		boolean curse,
		boolean enchantingTable,
		boolean tradeable,
		boolean randomLoot,
		List<String> exclusiveWith,
		List<String> tags,
		String effects,
		int bookLevel
) {
	/** Fixed number of pre-registered enchantment carriers; a world holds at most this many generated enchantments. */
	public static final int SLOTS = 128;
	public static final int MAX_LEVEL = 10;
	public static final Set<String> SLOT_GROUPS = Set.of("any", "mainhand", "offhand", "hand", "head", "chest", "legs",
			"feet", "armor", "body", "saddle");
	public static final Set<String> CATEGORIES = Set.of("swords", "pickaxes", "axes", "shovels", "hoes", "tools", "bows",
			"crossbows", "helmets", "chestplates", "leggings", "boots", "armor", "items");
	private static final Pattern ID = Pattern.compile("#?[a-z0-9_.-]+:[a-z0-9_./-]+");

	public DynamicEnchantmentSpec {
		if (slot < -1 || slot >= SLOTS) {
			throw new IllegalArgumentException("Enchantment slot must be -1 (unassigned) or 0-" + (SLOTS - 1));
		}
		name = name == null ? "" : name.strip();
		if (name.isEmpty()) ValidationProblems.report("An enchantment needs a name");
		if (name.length() > 40) ValidationProblems.report("Enchantment names are at most 40 characters");
		if (maxLevel < 1 || maxLevel > MAX_LEVEL) ValidationProblems.report("Enchantment maxLevel must be 1-" + MAX_LEVEL);
		supportedItems = targets(supportedItems, "supportedItems");
		if (supportedItems.isEmpty()) ValidationProblems.report("An enchantment needs at least one supported item target");
		primaryItems = targets(primaryItems, "primaryItems");
		if (weight < 1 || weight > 1024) ValidationProblems.report("Enchantment weight must be 1-1024");
		if (minCostBase < 0 || minCostBase > 200 || maxCostBase < 0 || maxCostBase > 200) {
			ValidationProblems.report("Enchantment cost bases must be 0-200");
		}
		if (minCostPerLevel < 0 || minCostPerLevel > 100 || maxCostPerLevel < 0 || maxCostPerLevel > 100) {
			ValidationProblems.report("Enchantment cost per level must be 0-100");
		}
		for (int level = 1; level <= Math.max(1, Math.min(maxLevel, MAX_LEVEL)); level++) {
			if (maxCost(maxCostBase, maxCostPerLevel, level) < minCost(minCostBase, minCostPerLevel, level)) {
				ValidationProblems.report("Enchantment max cost is below its min cost at level " + level
						+ " (no enchanting power could roll it)");
				break;
			}
		}
		if (anvilCost < 0 || anvilCost > 40) ValidationProblems.report("Enchantment anvilCost must be 0-40");
		List<String> normalizedSlots = new ArrayList<>();
		for (String group : slots == null ? List.<String>of() : slots) {
			String value = group == null ? "" : group.strip().toLowerCase(Locale.ROOT);
			if (!SLOT_GROUPS.contains(value)) {
				ValidationProblems.report("Unknown enchantment slot '" + group + "'; use one of " + SLOT_GROUPS);
			} else if (!normalizedSlots.contains(value)) normalizedSlots.add(value);
		}
		slots = List.copyOf(normalizedSlots);
		if (slots.isEmpty()) ValidationProblems.report("An enchantment needs at least one slot group (e.g. mainhand)");
		if (treasure) enchantingTable = false;
		exclusiveWith = ids(exclusiveWith, "exclusiveWith", true);
		tags = ids(tags, "tags", false);
		effects = effects == null || effects.isBlank() ? "{}" : effects.strip();
		if (!effects.startsWith("{")) ValidationProblems.report("Enchantment effects must be a JSON object");
		if (effects.length() > 32_768) ValidationProblems.report("Enchantment effects JSON is at most 32 KiB");
		if (bookLevel < 1 || bookLevel > Math.max(1, maxLevel)) {
			ValidationProblems.report("Enchantment bookLevel must be 1-maxLevel");
		}
	}

	/**
	 * A non-treasure enchantment with vanilla "uncommon" odds (weight 5), power min 5+10/level max 55+10/level, anvil
	 * cost 4, offered by the table, librarians, and random loot, with no effects yet.
	 */
	public static DynamicEnchantmentSpec of(String name, int maxLevel, List<String> supportedItems, List<String> slots) {
		return new DynamicEnchantmentSpec(-1, name, maxLevel, supportedItems, List.of(), 5, 5, 10, 55, 10, 4, slots,
				false, false, true, true, true, List.of(), List.of(), "{}", 1);
	}

	public DynamicEnchantmentSpec withSlot(int value) {
		return new DynamicEnchantmentSpec(value, name, maxLevel, supportedItems, primaryItems, weight, minCostBase,
				minCostPerLevel, maxCostBase, maxCostPerLevel, anvilCost, slots, treasure, curse, enchantingTable,
				tradeable, randomLoot, exclusiveWith, tags, effects, bookLevel);
	}

	/** Targets the enchanting table offers it for; books and anvils still use {@code supportedItems}. */
	public DynamicEnchantmentSpec withPrimaryItems(String... targets) {
		return new DynamicEnchantmentSpec(slot, name, maxLevel, supportedItems, List.of(targets), weight, minCostBase,
				minCostPerLevel, maxCostBase, maxCostPerLevel, anvilCost, slots, treasure, curse, enchantingTable,
				tradeable, randomLoot, exclusiveWith, tags, effects, bookLevel);
	}

	public DynamicEnchantmentSpec withWeight(int value) {
		return new DynamicEnchantmentSpec(slot, name, maxLevel, supportedItems, primaryItems, value, minCostBase,
				minCostPerLevel, maxCostBase, maxCostPerLevel, anvilCost, slots, treasure, curse, enchantingTable,
				tradeable, randomLoot, exclusiveWith, tags, effects, bookLevel);
	}

	/** Enchanting power window per level: level L rolls when power is within [minBase+minPer*(L-1), maxBase+maxPer*(L-1)]. */
	public DynamicEnchantmentSpec withCosts(int minBase, int minPerLevel, int maxBase, int maxPerLevel) {
		return new DynamicEnchantmentSpec(slot, name, maxLevel, supportedItems, primaryItems, weight, minBase,
				minPerLevel, maxBase, maxPerLevel, anvilCost, slots, treasure, curse, enchantingTable,
				tradeable, randomLoot, exclusiveWith, tags, effects, bookLevel);
	}

	public DynamicEnchantmentSpec withAnvilCost(int value) {
		return new DynamicEnchantmentSpec(slot, name, maxLevel, supportedItems, primaryItems, weight, minCostBase,
				minCostPerLevel, maxCostBase, maxCostPerLevel, value, slots, treasure, curse, enchantingTable,
				tradeable, randomLoot, exclusiveWith, tags, effects, bookLevel);
	}

	/** Treasure: never from the enchanting table; from loot, librarians, and books (like Mending). */
	public DynamicEnchantmentSpec asTreasure() {
		return new DynamicEnchantmentSpec(slot, name, maxLevel, supportedItems, primaryItems, weight, minCostBase,
				minCostPerLevel, maxCostBase, maxCostPerLevel, anvilCost, slots, true, curse, false,
				tradeable, randomLoot, exclusiveWith, tags, effects, bookLevel);
	}

	/** A curse: red name, survives the grindstone. Vanilla curses are also treasure ({@link #asTreasure()}). */
	public DynamicEnchantmentSpec asCurse() {
		return new DynamicEnchantmentSpec(slot, name, maxLevel, supportedItems, primaryItems, weight, minCostBase,
				minCostPerLevel, maxCostBase, maxCostPerLevel, anvilCost, slots, treasure, true, enchantingTable,
				tradeable, randomLoot, exclusiveWith, tags, effects, bookLevel);
	}

	/** Where it can be found besides its own tome and anvils. */
	public DynamicEnchantmentSpec withAvailability(boolean table, boolean librarianTrades, boolean loot) {
		return new DynamicEnchantmentSpec(slot, name, maxLevel, supportedItems, primaryItems, weight, minCostBase,
				minCostPerLevel, maxCostBase, maxCostPerLevel, anvilCost, slots, treasure, curse, table,
				librarianTrades, loot, exclusiveWith, tags, effects, bookLevel);
	}

	public DynamicEnchantmentSpec withExclusive(String... enchantments) {
		return new DynamicEnchantmentSpec(slot, name, maxLevel, supportedItems, primaryItems, weight, minCostBase,
				minCostPerLevel, maxCostBase, maxCostPerLevel, anvilCost, slots, treasure, curse, enchantingTable,
				tradeable, randomLoot, List.of(enchantments), tags, effects, bookLevel);
	}

	public DynamicEnchantmentSpec withTags(String... enchantmentTags) {
		return new DynamicEnchantmentSpec(slot, name, maxLevel, supportedItems, primaryItems, weight, minCostBase,
				minCostPerLevel, maxCostBase, maxCostPerLevel, anvilCost, slots, treasure, curse, enchantingTable,
				tradeable, randomLoot, exclusiveWith, List.of(enchantmentTags), effects, bookLevel);
	}

	/** The vanilla {@code effects} object of an enchantment JSON, e.g. {@code {"minecraft:damage":[...]}}. */
	public DynamicEnchantmentSpec withEffects(String effectsJson) {
		return new DynamicEnchantmentSpec(slot, name, maxLevel, supportedItems, primaryItems, weight, minCostBase,
				minCostPerLevel, maxCostBase, maxCostPerLevel, anvilCost, slots, treasure, curse, enchantingTable,
				tradeable, randomLoot, exclusiveWith, tags, effectsJson, bookLevel);
	}

	public DynamicEnchantmentSpec withBookLevel(int value) {
		return new DynamicEnchantmentSpec(slot, name, maxLevel, supportedItems, primaryItems, weight, minCostBase,
				minCostPerLevel, maxCostBase, maxCostPerLevel, anvilCost, slots, treasure, curse, enchantingTable,
				tradeable, randomLoot, exclusiveWith, tags, effects, value);
	}

	public int minCost(int level) {
		return minCost(minCostBase, minCostPerLevel, level);
	}

	public int maxCost(int level) {
		return maxCost(maxCostBase, maxCostPerLevel, level);
	}

	/** The targets the enchanting table uses. */
	public List<String> effectivePrimaryItems() {
		return primaryItems.isEmpty() ? supportedItems : primaryItems;
	}

	private static int minCost(int base, int perLevel, int level) {
		return base + perLevel * (level - 1);
	}

	private static int maxCost(int base, int perLevel, int level) {
		return base + perLevel * (level - 1);
	}

	private static List<String> targets(List<String> values, String field) {
		Set<String> normalized = new LinkedHashSet<>();
		for (String value : values == null ? List.<String>of() : values) {
			String target = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
			if (!target.contains(":")) target = target.startsWith("#") ? "#minecraft:" + target.substring(1) : "minecraft:" + target;
			if (!ID.matcher(target).matches()) {
				ValidationProblems.report("Enchantment " + field + " target '" + value + "' is not an item id or #tag");
				continue;
			}
			if (target.startsWith("#little_chemistry:") && !CATEGORIES.contains(target.substring(18))) {
				ValidationProblems.report("Unknown generated category " + target + "; use #little_chemistry: one of "
						+ CATEGORIES);
				continue;
			}
			normalized.add(target);
		}
		if (normalized.size() > 16) ValidationProblems.report("Enchantment " + field + " has at most 16 targets");
		return List.copyOf(normalized);
	}

	private static List<String> ids(List<String> values, String field, boolean allowTags) {
		Set<String> normalized = new LinkedHashSet<>();
		for (String value : values == null ? List.<String>of() : values) {
			String id = value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
			if (id.startsWith("#") && !allowTags) id = id.substring(1);
			if (!id.contains(":")) id = id.startsWith("#") ? "#minecraft:" + id.substring(1) : "minecraft:" + id;
			if (!ID.matcher(id).matches()) {
				ValidationProblems.report("Enchantment " + field + " entry '" + value + "' is not an id");
				continue;
			}
			normalized.add(id);
		}
		if (normalized.size() > 32) ValidationProblems.report("Enchantment " + field + " has at most 32 entries");
		return List.copyOf(normalized);
	}
}
