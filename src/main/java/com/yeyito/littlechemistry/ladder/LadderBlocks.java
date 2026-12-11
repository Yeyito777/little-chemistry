package com.yeyito.littlechemistry.ladder;

import com.yeyito.littlechemistry.transport.HostCharge;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;

/** The ladder benches' blocks, items, and shared block entity type. */
public final class LadderBlocks {
	public static final Map<LadderTier, BenchBlock> BLOCKS = new EnumMap<>(LadderTier.class);
	public static final Map<LadderTier, Item> ITEMS = new EnumMap<>(LadderTier.class);
	public static BlockEntityType<BenchBlockEntity> BENCH_ENTITY;

	private LadderBlocks() {
	}

	static void register() {
		for (LadderTier tier : LadderTier.values()) {
			Identifier id = Identifier.fromNamespaceAndPath("little_chemistry", tier.id);
			ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, id);
			BenchBlock block = Registry.register(BuiltInRegistries.BLOCK, blockKey, new BenchBlock(tier,
					BlockBehaviour.Properties.of().setId(blockKey).mapColor(MapColor.METAL).strength(3.5F, 6.0F)
							.requiresCorrectToolForDrops().sound(SoundType.METAL)));
			ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, id);
			Item item = Registry.register(BuiltInRegistries.ITEM, itemKey,
					new BenchItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()));
			BLOCKS.put(tier, block);
			ITEMS.put(tier, item);
		}
		BENCH_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
				Identifier.fromNamespaceAndPath("little_chemistry", "bench"),
				new BlockEntityType<>(BenchBlockEntity::new, Set.copyOf(BLOCKS.values())));
		HostCharge.LOOKUP.registerForBlockEntity((entity, side) -> entity.chargeStorage(), BENCH_ENTITY);
		net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(
				Registries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath("little_chemistry", "main")))
				.register(output -> ITEMS.values().forEach(output::accept));
	}
}
