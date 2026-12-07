package com.yeyito.littlechemistry.trait;

import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;

import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sensible default traits of vanilla things (lava is a heat source, iron is metal and magnetic, wool is flammable),
 * derived from registry ids and built-in item components so they are stable from bootstrap and cached per object.
 * Inventions read and react to these exactly like declared traits.
 */
public final class VanillaTraits {
	private static final Map<Item, DynamicTraitSet> ITEMS = new ConcurrentHashMap<>();
	private static final Map<BlockState, DynamicTraitSet> BLOCKS = new ConcurrentHashMap<>();
	private static final Map<EntityType<?>, DynamicTraitSet> ENTITIES = new ConcurrentHashMap<>();
	private static final Map<Fluid, DynamicTraitSet> FLUIDS = new ConcurrentHashMap<>();
	private static final Map<MobEffect, DynamicTraitSet> EFFECTS = new ConcurrentHashMap<>();

	private static final Map<String, Integer> HEAT = Map.ofEntries(
			Map.entry("lava", 15), Map.entry("lava_bucket", 15), Map.entry("lava_cauldron", 15),
			Map.entry("fire", 12), Map.entry("soul_fire", 10), Map.entry("magma_block", 6), Map.entry("magma_cream", 4),
			Map.entry("blaze_rod", 10), Map.entry("blaze_powder", 8), Map.entry("fire_charge", 10),
			Map.entry("campfire", 8), Map.entry("soul_campfire", 6), Map.entry("torch", 4), Map.entry("wall_torch", 4),
			Map.entry("soul_torch", 3), Map.entry("soul_wall_torch", 3), Map.entry("lantern", 3),
			Map.entry("soul_lantern", 2), Map.entry("furnace", 6), Map.entry("blast_furnace", 8), Map.entry("smoker", 5),
			Map.entry("blaze", 10), Map.entry("magma_cube", 6), Map.entry("strider", 3), Map.entry("small_fireball", 8),
			Map.entry("fireball", 10), Map.entry("ghast", 2));
	/** Blocks that are only hot while lit. */
	private static final Set<String> LIT_HEAT = Set.of("campfire", "soul_campfire", "furnace", "blast_furnace", "smoker");
	private static final Map<String, Integer> COLD = Map.ofEntries(
			Map.entry("ice", 4), Map.entry("packed_ice", 6), Map.entry("blue_ice", 10), Map.entry("frosted_ice", 4),
			Map.entry("snow", 2), Map.entry("snow_block", 2), Map.entry("snowball", 1), Map.entry("powder_snow", 3),
			Map.entry("powder_snow_bucket", 3), Map.entry("powder_snow_cauldron", 3), Map.entry("snow_golem", 4),
			Map.entry("stray", 2), Map.entry("polar_bear", 1));
	private static final Map<String, Integer> EXPLOSIVE = Map.of("tnt", 4, "tnt_minecart", 4, "gunpowder", 1,
			"fire_charge", 1, "end_crystal", 6, "firework_rocket", 1, "creeper", 3, "wither_skull", 1);
	private static final Map<String, Integer> MAGICAL = Map.ofEntries(
			Map.entry("enchanted_book", 10), Map.entry("experience_bottle", 5), Map.entry("ender_pearl", 5),
			Map.entry("ender_eye", 8), Map.entry("nether_star", 50), Map.entry("dragon_breath", 20),
			Map.entry("dragon_egg", 50), Map.entry("end_crystal", 30), Map.entry("totem_of_undying", 20),
			Map.entry("enchanting_table", 20), Map.entry("amethyst_shard", 3), Map.entry("lapis_lazuli", 2),
			Map.entry("blaze_rod", 5), Map.entry("enchanted_golden_apple", 20), Map.entry("beacon", 30),
			Map.entry("conduit", 20), Map.entry("witch", 10), Map.entry("evoker", 20), Map.entry("illusioner", 20),
			Map.entry("vex", 5), Map.entry("allay", 5), Map.entry("enderman", 5), Map.entry("ender_dragon", 100),
			Map.entry("shulker", 5), Map.entry("blaze", 5), Map.entry("end_portal_frame", 20));
	private static final Map<String, Integer> HOLY = Map.of("golden_apple", 2, "enchanted_golden_apple", 5,
			"totem_of_undying", 5, "beacon", 5, "conduit", 3, "nether_star", 5);
	private static final Map<String, Integer> CURSED = Map.of("wither_skeleton_skull", 3, "wither_rose", 2,
			"soul_sand", 1, "soul_soil", 1, "wither", 5, "wither_skeleton", 3, "warden", 3);
	private static final Map<String, Integer> TOXIC = Map.of("rotten_flesh", 1, "spider_eye", 2, "poisonous_potato", 2,
			"pufferfish", 3, "fermented_spider_eye", 2, "wither_rose", 3, "cave_spider", 2, "bogged", 1);
	private static final Set<String> IRON_THINGS = Set.of("bucket", "minecart", "anvil", "chipped_anvil", "damaged_anvil",
			"cauldron", "hopper", "rail", "powered_rail", "detector_rail", "activator_rail", "chain", "shears", "compass",
			"flint_and_steel", "heavy_weighted_pressure_plate", "lodestone", "iron_golem", "smithing_table", "blast_furnace",
			"piston", "sticky_piston", "tripwire_hook", "crossbow");
	private static final Set<String> CONDUCTIVE = Set.of("redstone", "redstone_block", "redstone_wire", "redstone_torch",
			"redstone_wall_torch", "repeater", "comparator", "lightning_rod", "water", "water_bucket", "water_cauldron");
	private static final Set<String> SHARP = Set.of("shears", "arrow", "spectral_arrow", "tipped_arrow", "trident",
			"cactus", "sweet_berry_bush", "pointed_dripstone", "sword", "stonecutter");
	private static final Set<String> LIQUID = Set.of("water_bucket", "lava_bucket", "milk_bucket", "potion", "splash_potion",
			"lingering_potion", "honey_bottle", "experience_bottle", "water", "lava", "water_cauldron", "lava_cauldron");
	private static final Set<String> ORGANIC_WORDS = Set.of("log", "wood", "planks", "leaves", "sapling", "wool", "carpet",
			"mushroom", "wheat", "seeds", "bone", "leather", "feather", "string", "slime", "honey", "moss", "vine", "kelp",
			"bamboo", "sugar", "flower", "tulip", "rose", "daisy", "orchid", "allium", "bluet", "lilac", "peony", "fern",
			"grass", "egg", "hay", "cactus", "melon", "pumpkin", "stem", "roots", "fungus", "wart", "coral", "sponge",
			"stick", "paper", "book", "beehive", "bee_nest", "chorus", "dripleaf", "azalea", "lily", "sculk", "web");
	private static final Set<String> NOT_ORGANIC_MOBS = Set.of("iron_golem", "snow_golem", "copper_golem", "blaze",
			"breeze", "vex", "allay", "shulker", "armor_stand", "magma_cube", "end_crystal");

	private VanillaTraits() {
	}

	public static DynamicTraitSet item(Item item) {
		DynamicTraitSet cached = ITEMS.get(item);
		if (cached != null) return cached;
		// Item components are data-driven in 26.3 and bound only once a world's registries load.
		if (!item.builtInRegistryHolder().areComponentsBound()) return computeItem(item, false);
		return ITEMS.computeIfAbsent(item, unbound -> computeItem(unbound, true));
	}

	/** Forgets cached item defaults (components can change with data packs). */
	static void clearItems() {
		ITEMS.clear();
	}

	public static DynamicTraitSet block(BlockState state) {
		return BLOCKS.computeIfAbsent(state, VanillaTraits::computeBlock);
	}

	public static DynamicTraitSet entity(EntityType<?> type) {
		return ENTITIES.computeIfAbsent(type, VanillaTraits::computeEntity);
	}

	public static DynamicTraitSet fluid(FluidState state) {
		return FLUIDS.computeIfAbsent(state.getType(), VanillaTraits::computeFluid);
	}

	public static DynamicTraitSet effect(Holder<MobEffect> effect) {
		return EFFECTS.computeIfAbsent(effect.value(), ignored -> computeEffect(effect));
	}

	/** Per-stack traits that depend on the stack, not the item: enchantments make it magical. */
	static DynamicTraitSet stackExtras(ItemStack stack) {
		var enchantments = stack.get(DataComponents.ENCHANTMENTS);
		var stored = stack.get(DataComponents.STORED_ENCHANTMENTS);
		int levels = 0;
		if (enchantments != null) for (var entry : enchantments.entrySet()) levels += entry.getIntValue();
		if (stored != null) for (var entry : stored.entrySet()) levels += entry.getIntValue();
		return levels <= 0 ? DynamicTraitSet.EMPTY : DynamicTraitSet.EMPTY.with("magical", 5.0 * levels);
	}

	static DynamicTraitSet byId(String path) {
		TreeMap<String, String> traits = new TreeMap<>();
		if (path.endsWith("_spawn_egg")) return DynamicTraitSet.EMPTY;
		Integer heat = HEAT.get(path);
		if (heat != null) traits.put("heat_source", Integer.toString(heat));
		Integer cold = COLD.get(path);
		if (cold != null) traits.put("cold", Integer.toString(cold));
		Integer explosive = EXPLOSIVE.get(path);
		if (explosive != null) traits.put("explosive", Integer.toString(explosive));
		Integer magical = MAGICAL.get(path);
		if (magical != null) traits.put("magical", Integer.toString(magical));
		Integer holy = HOLY.get(path);
		if (holy != null) traits.put("holy", Integer.toString(holy));
		Integer cursed = CURSED.get(path);
		if (cursed != null) traits.put("cursed", Integer.toString(cursed));
		Integer toxic = TOXIC.get(path);
		if (toxic != null) traits.put("toxic", Integer.toString(toxic));
		boolean food = path.contains("golden_apple") || path.equals("golden_carrot");
		if (path.contains("netherite")) traits.put("metal", "netherite");
		else if ((path.contains("gold") && !food && !path.contains("marigold")) || path.equals("bell")) {
			traits.put("metal", "gold");
			traits.put("conductive", "");
		} else if (path.contains("copper")) {
			traits.put("metal", "copper");
			traits.put("conductive", "");
		} else if (path.contains("iron") || IRON_THINGS.contains(path) || path.endsWith("_minecart")
				|| path.endsWith("_bucket") && !path.equals("powder_snow_bucket") && !path.equals("lava_bucket")) {
			traits.put("metal", "iron");
			traits.put("magnetic", path.equals("lodestone") ? "10" : "");
			traits.put("conductive", "");
		}
		String gem = gem(path);
		if (gem != null) traits.put("gem", gem);
		if (CONDUCTIVE.contains(path)) traits.put("conductive", "");
		if (SHARP.contains(path) || path.endsWith("_sword") || path.endsWith("_axe") && !path.endsWith("pickaxe")
				|| path.endsWith("_spear")) {
			traits.put("sharp", "");
		}
		if (LIQUID.contains(path) || path.endsWith("_bucket") && !path.equals("bucket") && !path.equals("powder_snow_bucket")) {
			traits.put("liquid", "");
		}
		if (path.endsWith("_wool") || path.endsWith("_carpet")) traits.put("insulating", "");
		if (path.equals("anvil") || path.endsWith("_anvil")) traits.put("heavy", "1000");
		if (traits.get("metal") == null && traits.get("gem") == null && organicWord(path)) traits.put("organic", "");
		return new DynamicTraitSet(traits, java.util.List.of());
	}

	private static boolean organicWord(String path) {
		for (String part : path.split("_")) if (ORGANIC_WORDS.contains(part)) return true;
		return false;
	}

	private static String gem(String path) {
		if (path.contains("diamond")) return "diamond";
		if (path.contains("emerald")) return "emerald";
		if (path.contains("amethyst")) return "amethyst";
		if (path.contains("quartz")) return "quartz";
		if (path.contains("lapis")) return "lapis";
		if (path.equals("prismarine_crystals")) return "prismarine";
		if (path.equals("echo_shard")) return "echo";
		return null;
	}

	private static DynamicTraitSet computeItem(Item item, boolean components) {
		Identifier id = BuiltInRegistries.ITEM.getKey(item);
		if (id == null || !"minecraft".equals(id.getNamespace())) return DynamicTraitSet.EMPTY;
		DynamicTraitSet traits = byId(id.getPath());
		ItemStack prototype = components ? new ItemStack(item) : ItemStack.EMPTY;
		if (prototype.has(DataComponents.FOOD) || prototype.has(DataComponents.CONSUMABLE)) {
			traits = traits.with("edible");
			if (!traits.has("liquid") && !traits.has("metal")) traits = traits.with("organic");
		}
		if (prototype.has(DataComponents.COOKING_FUEL)) {
			traits = traits.with("fuel");
			if (!traits.has("heat_source") && !traits.has("liquid")) traits = traits.with("flammable");
		}
		if (item instanceof BlockItem blockItem) {
			BlockState state = blockItem.getBlock().defaultBlockState();
			if (state.ignitedByLava()) traits = traits.with("flammable");
			int light = state.getLightEmission();
			if (light > 0) traits = traits.with("luminous", light);
		}
		return traits;
	}

	private static DynamicTraitSet computeBlock(BlockState state) {
		Block block = state.getBlock();
		Identifier id = BuiltInRegistries.BLOCK.getKey(block);
		if (id == null || !"minecraft".equals(id.getNamespace())) return DynamicTraitSet.EMPTY;
		DynamicTraitSet traits = byId(id.getPath());
		if (LIT_HEAT.contains(id.getPath()) && state.hasProperty(BlockStateProperties.LIT)
				&& !state.getValue(BlockStateProperties.LIT)) {
			traits = traits.without("heat_source");
		}
		if (state.ignitedByLava()) traits = traits.with("flammable");
		int light = state.getLightEmission();
		if (light > 0) traits = traits.with("luminous", light);
		return traits;
	}

	private static DynamicTraitSet computeEntity(EntityType<?> type) {
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
		if (id == null || !"minecraft".equals(id.getNamespace())) return DynamicTraitSet.EMPTY;
		String path = id.getPath();
		DynamicTraitSet traits = byId(path);
		if (type.getCategory() != MobCategory.MISC && !NOT_ORGANIC_MOBS.contains(path)) traits = traits.with("organic");
		else if (path.equals("villager") || path.equals("wandering_trader") || path.equals("player")) {
			traits = traits.with("organic");
		}
		if (isUndead(path) && !traits.has("cursed")) traits = traits.with("cursed", 1);
		if (path.equals("iron_golem")) traits = traits.with("heavy", 400);
		return traits;
	}

	private static boolean isUndead(String path) {
		return switch (path) {
			case "zombie", "husk", "drowned", "zombie_villager", "zombified_piglin", "zoglin", "skeleton", "stray",
					"wither_skeleton", "bogged", "phantom", "wither", "skeleton_horse", "zombie_horse", "parched",
					"camel_husk" -> true;
			default -> false;
		};
	}

	private static DynamicTraitSet computeFluid(Fluid fluid) {
		if (fluid == Fluids.LAVA || fluid == Fluids.FLOWING_LAVA) {
			return DynamicTraitSet.of("liquid").with("heat_source", 15).with("luminous", 15);
		}
		if (fluid == Fluids.WATER || fluid == Fluids.FLOWING_WATER) return DynamicTraitSet.of("liquid", "conductive");
		return DynamicTraitSet.EMPTY;
	}

	private static DynamicTraitSet computeEffect(Holder<MobEffect> effect) {
		String path = effect.unwrapKey().map(key -> key.identifier().getPath()).orElse("");
		return switch (path) {
			case "poison" -> DynamicTraitSet.EMPTY.with("toxic", 2);
			case "wither" -> DynamicTraitSet.EMPTY.with("cursed", 3).with("toxic", 1);
			case "instant_health", "regeneration", "hero_of_the_village" -> DynamicTraitSet.EMPTY.with("holy", 1);
			case "instant_damage", "bad_omen", "darkness" -> DynamicTraitSet.EMPTY.with("cursed", 1);
			case "levitation", "invisibility", "night_vision", "slow_falling" -> DynamicTraitSet.EMPTY.with("magical", 5);
			case "glowing" -> DynamicTraitSet.EMPTY.with("luminous", 8);
			case "fire_resistance" -> DynamicTraitSet.of("insulating");
			default -> DynamicTraitSet.EMPTY;
		};
	}
}
