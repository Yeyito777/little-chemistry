package com.yeyito.littlechemistry.content;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Set;

/**
 * Item tags a generated stack belongs to although its shared carrier item does not: the {@code little_chemistry:item_tags}
 * component (declared by the definition, e.g. {@code minecraft:piglin_safe_armor}, {@code minecraft:freeze_immune_wearables},
 * {@code minecraft:piglin_loved}) plus tags implied by the definition's tool kind and held type, so generated pickaxes
 * take Efficiency and Fortune and generated axes strip logs like vanilla ones. Checked by {@code stack.is(tag)}.
 */
public record DynamicItemTags(List<TagKey<Item>> tags) {
	public static final int MAX_TAGS = 32;
	public static final Codec<DynamicItemTags> CODEC = TagKey.codec(Registries.ITEM).listOf(0, MAX_TAGS)
			.xmap(DynamicItemTags::new, DynamicItemTags::tags);
	public static final StreamCodec<ByteBuf, DynamicItemTags> STREAM_CODEC = TagKey.<Item>streamCodec(Registries.ITEM)
			.apply(ByteBufCodecs.list(MAX_TAGS)).map(DynamicItemTags::new, DynamicItemTags::tags);

	private static final Set<TagKey<Item>> MINING = Set.of(ItemTags.MINING_ENCHANTABLE, ItemTags.MINING_LOOT_ENCHANTABLE,
			ItemTags.DURABILITY_ENCHANTABLE, ItemTags.VANISHING_ENCHANTABLE);
	private static final Set<TagKey<Item>> PICKAXE = union(MINING, Set.of(ItemTags.PICKAXES));
	private static final Set<TagKey<Item>> SHOVEL = union(MINING, Set.of(ItemTags.SHOVELS));
	private static final Set<TagKey<Item>> HOE = union(MINING, Set.of(ItemTags.HOES));
	private static final Set<TagKey<Item>> AXE = union(MINING, Set.of(ItemTags.AXES, ItemTags.SHARP_WEAPON_ENCHANTABLE,
			ItemTags.WEAPON_ENCHANTABLE));
	private static final Set<TagKey<Item>> SWORD = Set.of(ItemTags.SWORDS, ItemTags.MELEE_WEAPON_ENCHANTABLE,
			ItemTags.SHARP_WEAPON_ENCHANTABLE, ItemTags.WEAPON_ENCHANTABLE, ItemTags.FIRE_ASPECT_ENCHANTABLE,
			ItemTags.SWEEPING_ENCHANTABLE, ItemTags.DURABILITY_ENCHANTABLE, ItemTags.VANISHING_ENCHANTABLE);
	private static final Set<TagKey<Item>> SPEAR = Set.of(ItemTags.SPEARS, ItemTags.LUNGE_ENCHANTABLE,
			ItemTags.MELEE_WEAPON_ENCHANTABLE, ItemTags.SHARP_WEAPON_ENCHANTABLE, ItemTags.WEAPON_ENCHANTABLE,
			ItemTags.FIRE_ASPECT_ENCHANTABLE, ItemTags.DURABILITY_ENCHANTABLE, ItemTags.VANISHING_ENCHANTABLE);
	private static final Set<TagKey<Item>> MACE = Set.of(ItemTags.MACE_ENCHANTABLE, ItemTags.WEAPON_ENCHANTABLE,
			ItemTags.FIRE_ASPECT_ENCHANTABLE, ItemTags.DURABILITY_ENCHANTABLE, ItemTags.VANISHING_ENCHANTABLE);
	private static final Set<TagKey<Item>> DAMAGEABLE = Set.of(ItemTags.DURABILITY_ENCHANTABLE,
			ItemTags.VANISHING_ENCHANTABLE);

	public DynamicItemTags {
		if (tags == null || tags.size() > MAX_TAGS) throw new IllegalArgumentException("At most " + MAX_TAGS + " item tags");
		tags = List.copyOf(tags);
	}

	public static DynamicItemTags of(TagKey<Item>... tags) {
		return new DynamicItemTags(List.of(tags));
	}

	/** True when a generated stack belongs to {@code tag} beyond its carrier's own tags. */
	public static boolean has(ItemStack stack, TagKey<Item> tag) {
		if (DynamicContentObjects.CONTENT_ID == null) return false;
		DynamicItemTags declared = stack.get(DynamicContentObjects.ITEM_TAGS);
		if (declared != null && declared.tags.contains(tag)) return true;
		DynamicContentDefinition definition = DynamicContentObjects.definition(stack);
		return definition != null && implied(definition.item()).contains(tag);
	}

	/** Tags a vanilla item of the same kind carries, so enchanting, anvils, and tag checks treat it alike. */
	public static Set<TagKey<Item>> implied(DynamicItemProperties item) {
		if (item == null) return Set.of();
		Set<TagKey<Item>> byHeld = switch (item.heldType()) {
			case SPEAR -> SPEAR;
			case MACE -> MACE;
			default -> Set.of();
		};
		Set<TagKey<Item>> byTool = switch (item.tool()) {
			case PICKAXE -> PICKAXE;
			case SHOVEL -> SHOVEL;
			case HOE -> HOE;
			case AXE -> AXE;
			case SWORD -> SWORD;
			case NONE -> item.durability() > 0 && item.enchantability() > 0 ? DAMAGEABLE : Set.of();
		};
		if (byHeld.isEmpty()) return byTool;
		if (byTool.isEmpty()) return byHeld;
		return union(byHeld, byTool);
	}

	private static Set<TagKey<Item>> union(Set<TagKey<Item>> left, Set<TagKey<Item>> right) {
		java.util.HashSet<TagKey<Item>> all = new java.util.HashSet<>(left);
		all.addAll(right);
		return Set.copyOf(all);
	}
}
