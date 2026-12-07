package com.yeyito.littlechemistry.content;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

/**
 * Block tags whose meaning changed in 26.3 and that generated content names with its older meaning. Before 26.3
 * {@code #minecraft:dirt} held every soil (grass, podzol, mycelium, moss, mud); now it is only dirt, coarse dirt, and
 * rooted dirt, and the soils are {@code #minecraft:substrate_overworld}. Saved definitions and the model's habit say
 * "#minecraft:dirt" for a flower's or a patch's ground, so it keeps meaning any soil.
 */
public final class BlockTags26 {
	private static final Identifier DIRT = Identifier.withDefaultNamespace("dirt");
	private static final Identifier SUBSTRATE = Identifier.withDefaultNamespace("substrate_overworld");

	private BlockTags26() {
	}

	/** The tag a {@code #namespace:path} reference (without the #) means. */
	public static TagKey<Block> tag(String reference) {
		Identifier id = Identifier.parse(reference);
		return TagKey.create(Registries.BLOCK, DIRT.equals(id) ? SUBSTRATE : id);
	}
}
