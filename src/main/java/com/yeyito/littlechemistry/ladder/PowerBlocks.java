package com.yeyito.littlechemistry.ladder;

import com.yeyito.littlechemistry.transport.DynamicTransportMedium;
import com.yeyito.littlechemistry.transport.HostCharge;
import com.yeyito.littlechemistry.transport.HostConduit;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** Hand-made power for the ladder: a coal-fired dynamo and copper cable on the engine's energy networks. */
public final class PowerBlocks {
	public static CoalDynamoBlock DYNAMO;
	public static CopperCableBlock CABLE;
	public static Item DYNAMO_ITEM;
	public static Item CABLE_ITEM;
	public static BlockEntityType<CoalDynamoBlockEntity> DYNAMO_ENTITY;
	private static final HostConduit COPPER = new HostConduit(DynamicTransportMedium.ENERGY, CopperCableBlock.RATE);

	private PowerBlocks() {
	}

	static void register() {
		ResourceKey<Block> dynamoKey = key(Registries.BLOCK, "coal_dynamo");
		DYNAMO = Registry.register(BuiltInRegistries.BLOCK, dynamoKey, new CoalDynamoBlock(BlockBehaviour.Properties.of()
				.setId(dynamoKey).mapColor(MapColor.STONE).strength(3.5F).requiresCorrectToolForDrops()
				.sound(SoundType.METAL).lightLevel(state -> state.getValue(CoalDynamoBlock.LIT) ? 13 : 0)));
		ResourceKey<Block> cableKey = key(Registries.BLOCK, "copper_cable");
		CABLE = Registry.register(BuiltInRegistries.BLOCK, cableKey, new CopperCableBlock(BlockBehaviour.Properties.of()
				.setId(cableKey).mapColor(MapColor.COLOR_ORANGE).strength(0.6F).sound(SoundType.COPPER).noOcclusion()));
		DYNAMO_ITEM = item("coal_dynamo", DYNAMO, List.of(
				"A furnace firebox under a copper-wound drum. Feed it coal, charcoal or any furnace fuel by hand or "
						+ "hopper; it makes charge for copper cable.",
				"Makes " + CoalDynamoBlockEntity.OUTPUT + " charge per tick while burning: enough for one Powered "
						+ "Workbench"));
		CABLE_ITEM = item("copper_cable", CABLE, List.of(
				"Rubber-jacketed copper wire. Carries charge between dynamos, benches, batteries and machines.",
				"Carries up to " + CopperCableBlock.RATE + " charge per tick"));
		DYNAMO_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
				Identifier.fromNamespaceAndPath("little_chemistry", "coal_dynamo"),
				new BlockEntityType<>(CoalDynamoBlockEntity::new, Set.of(DYNAMO)));
		HostCharge.LOOKUP.registerForBlockEntity((entity, side) -> entity.chargeStorage(), DYNAMO_ENTITY);
		HostConduit.LOOKUP.registerForBlocks((level, position, state, entity, context) -> COPPER, CABLE);
		net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(
				Registries.CREATIVE_MODE_TAB, Identifier.fromNamespaceAndPath("little_chemistry", "main")))
				.register(output -> {
					output.accept(DYNAMO_ITEM);
					output.accept(CABLE_ITEM);
				});
	}

	private static <T> ResourceKey<T> key(ResourceKey<? extends Registry<T>> registry, String id) {
		return ResourceKey.create(registry, Identifier.fromNamespaceAndPath("little_chemistry", id));
	}

	private static Item item(String id, Block block, List<String> lines) {
		ResourceKey<Item> itemKey = key(Registries.ITEM, id);
		return Registry.register(BuiltInRegistries.ITEM, itemKey,
				new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()) {
					@Override
					public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
							Consumer<Component> builder, TooltipFlag flag) {
						builder.accept(Component.literal(lines.get(0)).withStyle(ChatFormatting.GRAY));
						builder.accept(Component.literal(lines.get(1)).withStyle(ChatFormatting.DARK_AQUA));
					}
				});
	}
}
