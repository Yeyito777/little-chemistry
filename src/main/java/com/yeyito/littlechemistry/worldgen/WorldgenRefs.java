package com.yeyito.littlechemistry.worldgen;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Resolution of the textual block, item, and biome references in worldgen specs against the registries. */
public final class WorldgenRefs {
	private WorldgenRefs() {
	}

	/** Matches any of a list of block ids and #tags; unknown ids throw. */
	public static Predicate<BlockState> blocks(List<String> references) {
		Set<Block> blocks = new HashSet<>();
		List<TagKey<Block>> tags = new ArrayList<>();
		for (String reference : references) {
			if (reference.startsWith("#")) {
				tags.add(com.yeyito.littlechemistry.content.BlockTags26.tag(reference.substring(1)));
			} else {
				Identifier id = Identifier.parse(reference);
				if (!BuiltInRegistries.BLOCK.containsKey(id)) throw new IllegalArgumentException("Unknown block " + reference);
				blocks.add(BuiltInRegistries.BLOCK.getValue(id));
			}
		}
		Set<Block> exact = Set.copyOf(blocks);
		List<TagKey<Block>> tagList = List.copyOf(tags);
		return state -> {
			if (exact.contains(state.getBlock())) return true;
			for (TagKey<Block> tag : tagList) if (state.is(tag)) return true;
			return false;
		};
	}

	/** Every #tag in the list that the registry does not know (only meaningful once tags are loaded). */
	public static List<String> unknownBlockTags(List<String> references) {
		List<String> unknown = new ArrayList<>();
		for (String reference : references) {
			if (!reference.startsWith("#")) continue;
			TagKey<Block> tag = TagKey.create(Registries.BLOCK, Identifier.parse(reference.substring(1)));
			if (BuiltInRegistries.BLOCK.get(tag).isEmpty()) unknown.add(reference);
		}
		return unknown;
	}

	/** A block state such as {@code minecraft:oak_stairs[facing=east]}. */
	public static BlockState state(String reference) {
		try {
			return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, reference, false).blockState();
		} catch (CommandSyntaxException invalid) {
			throw new IllegalArgumentException("Invalid block state " + reference + ": " + invalid.getMessage());
		}
	}

	public static Item item(String reference) {
		Identifier id = Identifier.parse(reference);
		if (!BuiltInRegistries.ITEM.containsKey(id)) throw new IllegalArgumentException("Unknown item " + reference);
		return BuiltInRegistries.ITEM.getValue(id);
	}

	/** Compiled {@link DynamicBiomeFilter}: dimension ids plus biome keys and tags. */
	public record BiomeMatcher(boolean anyDimension, Set<String> dimensions, Set<ResourceKey<Biome>> biomes,
			List<TagKey<Biome>> biomeTags, Set<ResourceKey<Biome>> excluded, List<TagKey<Biome>> excludedTags) {
		public static BiomeMatcher of(DynamicBiomeFilter filter) {
			Set<ResourceKey<Biome>> biomes = new HashSet<>();
			List<TagKey<Biome>> biomeTags = new ArrayList<>();
			split(filter.biomes(), biomes, biomeTags);
			Set<ResourceKey<Biome>> excluded = new HashSet<>();
			List<TagKey<Biome>> excludedTags = new ArrayList<>();
			split(filter.excluded(), excluded, excludedTags);
			return new BiomeMatcher(filter.anyDimension(), Set.copyOf(filter.dimensions()), Set.copyOf(biomes),
					List.copyOf(biomeTags), Set.copyOf(excluded), List.copyOf(excludedTags));
		}

		private static void split(List<String> references, Set<ResourceKey<Biome>> keys, List<TagKey<Biome>> tags) {
			for (String reference : references) {
				if (reference.startsWith("#")) tags.add(TagKey.create(Registries.BIOME, Identifier.parse(reference.substring(1))));
				else keys.add(ResourceKey.create(Registries.BIOME, Identifier.parse(reference)));
			}
		}

		public boolean dimension(String dimensionId) {
			return anyDimension || dimensions.contains(dimensionId);
		}

		public boolean biome(Holder<Biome> biome) {
			for (ResourceKey<Biome> key : excluded) if (biome.is(key)) return false;
			for (TagKey<Biome> tag : excludedTags) if (biome.is(tag)) return false;
			if (biomes.isEmpty() && biomeTags.isEmpty()) return true;
			for (ResourceKey<Biome> key : biomes) if (biome.is(key)) return true;
			for (TagKey<Biome> tag : biomeTags) if (biome.is(tag)) return true;
			return false;
		}
	}
}
