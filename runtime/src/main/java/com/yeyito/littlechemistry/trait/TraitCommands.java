package com.yeyito.littlechemistry.trait;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yeyito.littlechemistry.runtime.Engine;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /littlechemistry traits [held|block|heat <radius>|give <trait> [value]]} and {@code /littlechemistry
 * wireless}: inspect the trait vocabulary, what the held stack or the targeted block is, the heat felt here, and every
 * wireless redstone binding. Operators only.
 */
public final class TraitCommands {
	private static final PermissionNode<Boolean> PERMISSION = PermissionNode.of(Engine.id("command.settings"));

	private TraitCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> com.yeyito.littlechemistry.host.RuntimeCommands.register(dispatcher, root -> literal(root)
						.then(literal("traits").requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
								.executes(TraitCommands::vocabulary)
								.then(literal("held").executes(TraitCommands::held))
								.then(literal("block").executes(TraitCommands::block))
								.then(literal("heat").then(argument("radius", IntegerArgumentType.integer(0, 8))
										.executes(TraitCommands::heat)))
								.then(literal("give").then(argument("trait", StringArgumentType.word())
										.executes(context -> give(context, ""))
										.then(argument("value", StringArgumentType.word())
												.executes(context -> give(context,
														StringArgumentType.getString(context, "value")))))))
						.then(literal("wireless").requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
								.executes(TraitCommands::wireless))));
	}

	private static int vocabulary(CommandContext<CommandSourceStack> context) {
		StringBuilder text = new StringBuilder("Traits (" + DynamicTraitRegistry.all().size() + "):");
		for (DynamicTraitDefinition definition : DynamicTraitRegistry.all()) {
			String coinedBy = DynamicTraitRegistry.coinedBy(definition.name());
			text.append("\n ").append(definition.name()).append(" (").append(definition.type().serializedName())
					.append(coinedBy == null ? "" : ", coined by " + coinedBy).append(")");
			var holders = DynamicTraitRegistry.holders(definition.name());
			if (!holders.isEmpty()) text.append(": ").append(String.join(", ", holders));
		}
		return reply(context, text.toString());
	}

	private static int held(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		var stack = player.getMainHandItem();
		return reply(context, stack.getHoverName().getString() + ": " + DynamicTraits.of(stack));
	}

	private static int block(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		Vec3 eye = player.getEyePosition();
		BlockHitResult hit = player.level().clip(new ClipContext(eye, eye.add(player.getViewVector(1).scale(8)),
				ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player));
		if (hit.getType() != HitResult.Type.BLOCK) return reply(context, "No block in reach");
		BlockPos position = hit.getBlockPos();
		return reply(context, player.level().getBlockState(position).getBlock().getName().getString() + " at "
				+ position.toShortString() + ": " + DynamicTraits.of(player.level(), position));
	}

	private static int heat(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		int radius = IntegerArgumentType.getInteger(context, "radius");
		BlockPos position = player.blockPosition();
		return reply(context, "Heat " + DynamicTraits.heatAt(player.level(), position, radius) + ", cold "
				+ DynamicTraits.coldAt(player.level(), position, radius) + " within " + radius);
	}

	private static int give(CommandContext<CommandSourceStack> context, String value)
			throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		String trait = StringArgumentType.getString(context, "trait");
		if (DynamicTraitRegistry.find(trait) == null) return reply(context, "Unknown trait " + trait);
		DynamicTraits.set(player.getMainHandItem(), trait, value);
		return reply(context, "Held stack: " + DynamicTraits.of(player.getMainHandItem()));
	}

	private static int wireless(CommandContext<CommandSourceStack> context) {
		var network = com.yeyito.littlechemistry.redstone.RedstoneCommandsBridge.describe();
		return reply(context, network);
	}

	private static int reply(CommandContext<CommandSourceStack> context, String text) {
		context.getSource().sendSuccess(() -> Component.literal(text), false);
		Engine.LOGGER.info(text);
		return 1;
	}
}
