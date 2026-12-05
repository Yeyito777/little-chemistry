package com.yeyito.littlechemistry.transport;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.content.DynamicBlockEntity;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicContentObjects;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** {@code /littlechemistry-transport}: inspect a block's buffers and measure network cost. Administrators only. */
public final class TransportCommands {
	private static final PermissionNode<Boolean> PERMISSION = PermissionNode.of(LittleChemistry.id("command.transport"));

	private TransportCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> dispatcher.register(
				literal("lctransport")
						.requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
						.then(literal("stats").executes(TransportCommands::stats))
						.then(literal("inspect").then(argument("pos", BlockPosArgument.blockPos())
								.executes(TransportCommands::inspect)))
						.then(literal("place").then(argument("pos", BlockPosArgument.blockPos())
								.then(argument("name", StringArgumentType.word())
										.executes(context -> place(context, BlockPosArgument.getLoadedBlockPos(context, "pos"),
												StringArgumentType.getString(context, "name"))))))
						.then(literal("valve").then(argument("pos", BlockPosArgument.blockPos())
								.then(literal("open").executes(context -> valve(context, true)))
								.then(literal("close").executes(context -> valve(context, false)))))
						.then(literal("bench").then(argument("pos", BlockPosArgument.blockPos())
								.then(argument("cable", StringArgumentType.word())
										.then(argument("source", StringArgumentType.word())
												.then(argument("sink", StringArgumentType.word())
														.then(argument("lines", IntegerArgumentType.integer(1, 256))
																.then(argument("length", IntegerArgumentType.integer(1, 256))
																		.executes(TransportCommands::bench))))))))));
	}

	private static int stats(CommandContext<CommandSourceStack> context) {
		ServerLevel level = context.getSource().getLevel();
		TransportNetworks networks = TransportNetworks.existing(level);
		String text = networks == null ? "No transport networks in this level" : networks.stats();
		context.getSource().sendSuccess(() -> Component.literal(text), false);
		return 1;
	}

	private static int inspect(CommandContext<CommandSourceStack> context)
			throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerLevel level = context.getSource().getLevel();
		BlockPos position = BlockPosArgument.getLoadedBlockPos(context, "pos");
		if (!(level.getBlockEntity(position) instanceof DynamicBlockEntity blockEntity) || blockEntity.contentId() == null) {
			context.getSource().sendFailure(Component.literal("No generated block there"));
			return 0;
		}
		DynamicContentDefinition definition = DynamicContentCatalog.find(blockEntity.contentId());
		TransportBlockState state = blockEntity.transport();
		StringBuilder text = new StringBuilder(definition == null ? "unknown" : definition.name());
		text.append(": charge ").append(state.charge()).append('/').append(state.chargeCapacity());
		text.append(", tank ").append(state.tankFluidName() == null ? "empty" : state.tankFluidName()).append(' ')
				.append(TransportUnits.toMb(state.tankDroplets())).append('/')
				.append(TransportUnits.toMb(state.tankCapacityDroplets())).append(" mB");
		text.append(", links ").append(Integer.toBinaryString(Math.max(0, state.links())));
		text.append(", light ").append(blockEntity.getBlockState().getValue(com.yeyito.littlechemistry.content.DynamicCarrierBlock.LIGHT_LEVEL));
		TransportNetworks networks = TransportNetworks.existing(level);
		if (networks != null) {
			for (DynamicTransportMedium medium : DynamicTransportMedium.values()) {
				TransportNetwork network = networks.networkAt(position, medium);
				if (network != null) {
					text.append(", ").append(medium.serializedName()).append(" network of ").append(network.conduits.length)
							.append(" segments, ").append(network.endpoints.length).append(" endpoints, rate ")
							.append(network.rate);
				}
			}
		}
		context.getSource().sendSuccess(() -> Component.literal(text.toString()), false);
		return 1;
	}

	private static int place(CommandContext<CommandSourceStack> context, BlockPos position, String name) {
		DynamicContentDefinition definition = DynamicContentCatalog.find(name);
		if (definition == null || definition.block() == null) {
			context.getSource().sendFailure(Component.literal("No generated block named " + name));
			return 0;
		}
		placeBlock(context.getSource().getLevel(), position, definition);
		return 1;
	}

	private static int valve(CommandContext<CommandSourceStack> context, boolean open)
			throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerLevel level = context.getSource().getLevel();
		BlockPos position = BlockPosArgument.getLoadedBlockPos(context, "pos");
		if (!Transport.setExtracting(level, position, open)) {
			context.getSource().sendFailure(Component.literal("Not a pipe segment"));
			return 0;
		}
		context.getSource().sendSuccess(() -> Component.literal("Valve " + (open ? "open" : "closed")), false);
		return 1;
	}

	static void placeBlock(ServerLevel level, BlockPos position, DynamicContentDefinition definition) {
		level.setBlock(position, DynamicContentObjects.BLOCK.defaultBlockState()
				.setValue(com.yeyito.littlechemistry.content.DynamicCarrierBlock.LIGHT_LEVEL, definition.block().lightLevel())
				.setValue(com.yeyito.littlechemistry.content.DynamicCarrierBlock.MATERIAL, definition.block().material()), 3);
		BlockEntity blockEntity = level.getBlockEntity(position);
		if (blockEntity != null) {
			ItemStack stack = DynamicContentObjects.createStack(definition);
			blockEntity.applyComponentsFromItemStack(stack);
			blockEntity.setChanged();
			level.sendBlockUpdated(position, blockEntity.getBlockState(), blockEntity.getBlockState(), 3);
		}
	}

	/** Builds {@code lines} parallel lines along +X: a charged source, {@code length} conduits, a sink; lines 2 blocks apart in +Z. */
	private static int bench(CommandContext<CommandSourceStack> context)
			throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerLevel level = context.getSource().getLevel();
		BlockPos origin = BlockPosArgument.getLoadedBlockPos(context, "pos");
		DynamicContentDefinition cable = DynamicContentCatalog.find(StringArgumentType.getString(context, "cable"));
		DynamicContentDefinition source = DynamicContentCatalog.find(StringArgumentType.getString(context, "source"));
		DynamicContentDefinition sink = DynamicContentCatalog.find(StringArgumentType.getString(context, "sink"));
		int lines = IntegerArgumentType.getInteger(context, "lines");
		int length = IntegerArgumentType.getInteger(context, "length");
		if (cable == null || source == null || sink == null) {
			context.getSource().sendFailure(Component.literal("Unknown generated block name"));
			return 0;
		}
		int placed = 0;
		for (int line = 0; line < lines; line++) {
			BlockPos start = origin.offset(0, 0, line * 2);
			placeBlock(level, start, source);
			// A charged source so the line carries charge from the first tick.
			if (level.getBlockEntity(start) instanceof DynamicBlockEntity generated) generated.transport().setCharge(Long.MAX_VALUE);
			for (int step = 1; step <= length; step++) placeBlock(level, start.offset(step, 0, 0), cable);
			placeBlock(level, start.offset(length + 1, 0, 0), sink);
			placed += length + 2;
		}
		int total = placed;
		context.getSource().sendSuccess(() -> Component.literal("Placed " + total + " blocks"), false);
		return total;
	}
}
