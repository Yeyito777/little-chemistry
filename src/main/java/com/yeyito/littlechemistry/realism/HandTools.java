package com.yeyito.littlechemistry.realism;

import com.yeyito.littlechemistry.LittleChemistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Little Chemistry's hand tools: a small realistic kit made in the 2x2 grid (flint and wood first, iron later) that
 * crafting recipes ask for by role tag ({@code #little_chemistry:tools/saws}, ...). Tools are worn, not consumed.
 */
public final class HandTools {
	public static final TagKey<Item> HAND_TOOLS = TooledShapedRecipe.HAND_TOOLS;
	public static final TagKey<Item> KNIVES = tag("tools/knives");
	public static final TagKey<Item> SAWS = tag("tools/saws");
	public static final TagKey<Item> HAMMERS = tag("tools/hammers");
	public static final TagKey<Item> SMITHING_HAMMERS = tag("tools/smithing_hammers");
	public static final TagKey<Item> CHISELS = tag("tools/chisels");
	public static final TagKey<Item> FILES = tag("tools/files");
	public static final TagKey<Item> WRENCHES = tag("tools/wrenches");
	public static final TagKey<Item> DRILLS = tag("tools/drills");

	private static final List<Item> ALL = new ArrayList<>();

	/** Turned up now and then when digging grass, dirt or sand ({@link LooseStones}); not a tool itself. */
	public static final Item LOOSE_STONE = registerPlain("loose_stone");

	// Stone age: loose stones, flint, wood and sticks, made by hand in the 2x2 grid in the first minutes. The stone
	// blade is the anywhere fallback (a knife and a saw, short-lived); flint is the better route.
	public static final Item STONE_BLADE = register("stone_blade", 24, props -> props.repairable(LOOSE_STONE));
	public static final Item FLINT_KNIFE = register("flint_knife", 64, props -> props.repairable(Items.FLINT));
	public static final Item FLINT_SAW = register("flint_saw", 64, props -> props.repairable(Items.FLINT));
	public static final Item WOODEN_MALLET = register("wooden_mallet", 96, props -> props.repairable(ItemTags.LOGS));
	// Iron age: forged from ingots with the tools before them.
	public static final Item IRON_HAMMER = register("iron_hammer", 250, HandTools::iron);
	public static final Item CHISEL = register("chisel", 200, HandTools::iron);
	public static final Item FILE = register("file", 200, HandTools::iron);
	public static final Item HACKSAW = register("hacksaw", 220, HandTools::iron);
	public static final Item WRENCH = register("wrench", 300, HandTools::iron);
	public static final Item HAND_DRILL = register("hand_drill", 180, HandTools::iron);

	private HandTools() {
	}

	/** Loads the class, which registers every tool. Call from the mod initializer. */
	public static void register() {
	}

	public static List<Item> all() {
		return Collections.unmodifiableList(ALL);
	}

	/**
	 * What a tool leaves in its slot after one craft: itself with one more damage, or nothing when that was its last
	 * point. Stations with their own recipe code can call this for any hand tool ingredient.
	 */
	public static @Nullable ItemStackTemplate remainder(ItemStack stack) {
		return ToolWear.remainder(stack);
	}

	private static Item.Properties iron(Item.Properties properties) {
		return properties.repairable(Items.IRON_INGOT);
	}

	private static Item register(String path, int durability, UnaryOperator<Item.Properties> extra) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LittleChemistry.id(path));
		Item item = Registry.register(BuiltInRegistries.ITEM, key,
				new HandToolItem(extra.apply(new Item.Properties().setId(key).durability(durability))));
		ALL.add(item);
		return item;
	}

	private static Item registerPlain(String path) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LittleChemistry.id(path));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key)));
	}

	private static TagKey<Item> tag(String path) {
		return TagKey.create(Registries.ITEM, LittleChemistry.id(path));
	}
}
