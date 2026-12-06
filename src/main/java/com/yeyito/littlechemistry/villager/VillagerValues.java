package com.yeyito.littlechemistry.villager;

import java.util.Map;
import java.util.Set;

/**
 * Rough worth of items in emeralds, for capping villager quest rewards and sizing the work a quest asks for. Anchored
 * on vanilla villager prices (a farmer buys 20 wheat for one emerald); unknown items fall back on their rarity and
 * tool/armor material. Pure: callers pass what they know about the item.
 */
public final class VillagerValues {
	/** Worth when a value is effectively "never a villager reward". */
	public static final double PRICELESS = 1000;

	/** Items no survival player can get: never asked for and never given. */
	private static final Set<String> UNOBTAINABLE = Set.of("air", "bedrock", "barrier", "command_block",
			"chain_command_block", "repeating_command_block", "command_block_minecart", "structure_block", "structure_void",
			"jigsaw", "debug_stick", "knowledge_book", "light", "spawner", "trial_spawner", "vault", "end_portal_frame",
			"reinforced_deepslate", "petrified_oak_slab", "budding_amethyst", "farmland", "dirt_path", "frogspawn",
			"test_block", "test_instance_block", "end_gateway", "end_portal", "nether_portal", "moving_piston",
			"player_head", "bundle_of_bundles", "water", "lava", "fire", "soul_fire");

	private static final Map<String, Double> PRICES = Map.ofEntries(
			Map.entry("emerald", 1.0), Map.entry("emerald_block", 9.0), Map.entry("emerald_ore", 1.5),
			Map.entry("diamond", 4.0), Map.entry("diamond_block", 36.0), Map.entry("netherite_ingot", 60.0),
			Map.entry("netherite_scrap", 15.0), Map.entry("ancient_debris", 15.0), Map.entry("iron_ingot", 0.25),
			Map.entry("iron_nugget", 0.03), Map.entry("raw_iron", 0.2), Map.entry("iron_block", 2.25),
			Map.entry("gold_ingot", 0.33), Map.entry("gold_nugget", 0.04), Map.entry("raw_gold", 0.3),
			Map.entry("gold_block", 3.0), Map.entry("copper_ingot", 0.08), Map.entry("raw_copper", 0.06),
			Map.entry("coal", 0.07), Map.entry("charcoal", 0.07), Map.entry("lapis_lazuli", 0.1),
			Map.entry("redstone", 0.05), Map.entry("quartz", 0.08), Map.entry("amethyst_shard", 0.15),
			Map.entry("wheat", 0.05), Map.entry("potato", 0.04), Map.entry("carrot", 0.04), Map.entry("beetroot", 0.07),
			Map.entry("pumpkin", 0.17), Map.entry("melon", 0.25), Map.entry("melon_slice", 0.03),
			Map.entry("sugar_cane", 0.05), Map.entry("bread", 0.2), Map.entry("apple", 0.2), Map.entry("cookie", 0.05),
			Map.entry("cake", 1.0), Map.entry("pumpkin_pie", 0.25), Map.entry("golden_carrot", 0.5),
			Map.entry("golden_apple", 4.0), Map.entry("enchanted_golden_apple", PRICELESS), Map.entry("egg", 0.05),
			Map.entry("sweet_berries", 0.05), Map.entry("glow_berries", 0.08), Map.entry("honey_bottle", 0.3),
			Map.entry("chicken", 0.07), Map.entry("porkchop", 0.07), Map.entry("beef", 0.1), Map.entry("mutton", 0.07),
			Map.entry("rabbit", 0.25), Map.entry("cooked_chicken", 0.12), Map.entry("cooked_porkchop", 0.15),
			Map.entry("cooked_beef", 0.15), Map.entry("cooked_mutton", 0.12), Map.entry("rabbit_stew", 0.5),
			Map.entry("cod", 0.07), Map.entry("salmon", 0.15), Map.entry("cooked_cod", 0.1),
			Map.entry("cooked_salmon", 0.2), Map.entry("tropical_fish", 0.3), Map.entry("pufferfish", 0.3),
			Map.entry("string", 0.07), Map.entry("feather", 0.04), Map.entry("leather", 0.17),
			Map.entry("rabbit_hide", 0.11), Map.entry("paper", 0.04), Map.entry("book", 0.25),
			Map.entry("writable_book", 0.5), Map.entry("bookshelf", 1.0), Map.entry("ink_sac", 0.1),
			Map.entry("glass", 0.1), Map.entry("glass_pane", 0.04), Map.entry("clay_ball", 0.1), Map.entry("clay", 0.4),
			Map.entry("brick", 0.1), Map.entry("stone", 0.05), Map.entry("cobblestone", 0.02),
			Map.entry("cobbled_deepslate", 0.02), Map.entry("dirt", 0.01), Map.entry("sand", 0.02),
			Map.entry("gravel", 0.02), Map.entry("flint", 0.04), Map.entry("stick", 0.01), Map.entry("torch", 0.03),
			Map.entry("rotten_flesh", 0.03), Map.entry("bone", 0.05), Map.entry("bone_meal", 0.02),
			Map.entry("gunpowder", 0.1), Map.entry("spider_eye", 0.1), Map.entry("slime_ball", 0.2),
			Map.entry("ender_pearl", 0.5), Map.entry("blaze_rod", 0.6), Map.entry("ghast_tear", 2.0),
			Map.entry("magma_cream", 0.3), Map.entry("phantom_membrane", 0.6), Map.entry("prismarine_shard", 0.2),
			Map.entry("prismarine_crystals", 0.2), Map.entry("nautilus_shell", 1.5), Map.entry("scute", 1.0),
			Map.entry("turtle_scute", 1.0), Map.entry("armadillo_scute", 0.5), Map.entry("glowstone_dust", 0.08),
			Map.entry("nether_wart", 0.1), Map.entry("glass_bottle", 0.05), Map.entry("experience_bottle", 1.0),
			Map.entry("name_tag", 2.0), Map.entry("saddle", 2.0), Map.entry("lead", 0.4), Map.entry("map", 0.5),
			Map.entry("compass", 1.0), Map.entry("clock", 1.0), Map.entry("bell", 4.0), Map.entry("arrow", 0.03),
			Map.entry("spectral_arrow", 0.1), Map.entry("tipped_arrow", 0.2), Map.entry("bow", 0.8),
			Map.entry("crossbow", 1.0), Map.entry("shield", 1.0), Map.entry("fishing_rod", 0.5),
			Map.entry("shears", 0.5), Map.entry("bucket", 0.75), Map.entry("water_bucket", 0.8),
			Map.entry("milk_bucket", 0.8), Map.entry("cauldron", 1.75), Map.entry("enchanted_book", 6.0),
			Map.entry("trident", 16.0), Map.entry("elytra", PRICELESS), Map.entry("totem_of_undying", 24.0),
			Map.entry("nether_star", PRICELESS), Map.entry("beacon", PRICELESS), Map.entry("conduit", PRICELESS),
			Map.entry("heart_of_the_sea", 24.0), Map.entry("dragon_egg", PRICELESS), Map.entry("dragon_head", PRICELESS),
			Map.entry("dragon_breath", 4.0), Map.entry("end_crystal", 8.0), Map.entry("heavy_core", PRICELESS),
			Map.entry("mace", PRICELESS), Map.entry("wither_skeleton_skull", 12.0), Map.entry("shulker_shell", 8.0),
			Map.entry("shulker_box", 16.0), Map.entry("echo_shard", 8.0), Map.entry("recovery_compass", 32.0),
			Map.entry("sniffer_egg", 16.0), Map.entry("trial_key", 2.0), Map.entry("ominous_trial_key", 8.0),
			Map.entry("breeze_rod", 1.0), Map.entry("white_wool", 0.06), Map.entry("oak_log", 0.05),
			Map.entry("oak_planks", 0.02), Map.entry("cactus", 0.05), Map.entry("kelp", 0.02),
			Map.entry("dried_kelp", 0.03), Map.entry("honeycomb", 0.3), Map.entry("goat_horn", 4.0));

	private VillagerValues() {
	}

	/** Whether a survival player can ever get the vanilla item at this registry path. */
	public static boolean obtainable(String path) {
		return !UNOBTAINABLE.contains(path) && !path.endsWith("_spawn_egg") && !path.startsWith("infested_")
				&& !path.contains("command_block");
	}

	/**
	 * Worth of one vanilla item in emeralds.
	 *
	 * @param path      registry path ("diamond_sword")
	 * @param rarity    0 common, 1 uncommon, 2 rare, 3 epic (vanilla item rarity)
	 * @param durable   whether it has durability (a tool, weapon, or armor piece)
	 */
	public static double vanilla(String path, int rarity, boolean durable) {
		if (!obtainable(path)) return PRICELESS;
		Double price = PRICES.get(path);
		if (price != null) return price;
		if (path.endsWith("_wool") || path.endsWith("_carpet") || path.endsWith("_dye")) return 0.06;
		if (path.endsWith("_log") || path.endsWith("_wood") || path.endsWith("_stem")) return 0.05;
		if (path.endsWith("_planks") || path.endsWith("_sapling") || path.endsWith("_leaves")) return 0.02;
		if (path.endsWith("_music_disc") || path.startsWith("music_disc_")) return 8;
		if (path.endsWith("_smithing_template")) return path.startsWith("netherite") ? 24 : 8;
		if (path.endsWith("_banner_pattern") || path.endsWith("_pottery_sherd")) return 2;
		if (path.endsWith("_horse_armor")) return path.startsWith("diamond") ? 12 : 4;
		if (durable) {
			double material = path.startsWith("netherite_") ? 70 : path.startsWith("diamond_") ? 10
					: path.startsWith("chainmail_") ? 3 : path.startsWith("iron_") || path.startsWith("golden_") ? 2
					: path.startsWith("copper_") ? 1 : path.startsWith("leather_") ? 0.6 : path.startsWith("stone_") ? 0.3
					: path.startsWith("wooden_") ? 0.15 : 1.5;
			return material;
		}
		return switch (rarity) {
			case 0 -> 0.1;
			case 1 -> 2;
			case 2 -> 8;
			default -> 24;
		};
	}

	/** Worth of one invented item by its rarity tier (0 common .. 5 mythical). */
	public static double invented(int tier) {
		return switch (Math.max(0, Math.min(5, tier))) {
			case 0 -> 0.5;
			case 1 -> 1.5;
			case 2 -> 4;
			case 3 -> 10;
			case 4 -> 24;
			default -> 60;
		};
	}
}
