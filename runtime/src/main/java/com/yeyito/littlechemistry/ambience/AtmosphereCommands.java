package com.yeyito.littlechemistry.ambience;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /littlechemistry atmosphere}: list the atmosphere where the caller stands, set a per-player value, fire a
 * stinger, play a transition. Operators only.
 */
final class AtmosphereCommands {
	private static final PermissionNode<Boolean> PERMISSION = PermissionNode.of(
			Identifier.fromNamespaceAndPath(Atmospheres.NAMESPACE, "command.settings"));

	private AtmosphereCommands() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> com.yeyito.littlechemistry.host.RuntimeCommands.register(dispatcher, root -> literal(root).then(literal("atmosphere")
						.requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
						.executes(AtmosphereCommands::list)
						.then(literal("value").then(argument("key", StringArgumentType.word())
								.then(argument("value", FloatArgumentType.floatArg()).executes(AtmosphereCommands::value))))
						.then(literal("stinger").then(argument("id", StringArgumentType.word())
								.executes(AtmosphereCommands::stinger)))
						.then(literal("transition").executes(context -> transition(context, null))
								.then(argument("id", StringArgumentType.word())
										.executes(context -> transition(context, StringArgumentType.getString(context, "id"))))))));
	}

	private static void reply(CommandContext<CommandSourceStack> context, String message) {
		context.getSource().sendSuccess(() -> Component.literal(message), false);
		Atmospheres.LOGGER.info(message);
	}

	private static int list(CommandContext<CommandSourceStack> context) {
		var dimension = context.getSource().getLevel().dimension();
		Atmospheres.Resolved resolved = Atmospheres.forDimension(dimension);
		reply(context, "Atmosphere of " + dimension.identifier() + (resolved == null ? ": vanilla"
				: (resolved.owner() == null ? "" : " (sounds of " + resolved.owner() + ")") + ":\n"
						+ resolved.atmosphere().describe().strip()));
		return 1;
	}

	private static int value(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		String key = StringArgumentType.getString(context, "key");
		float value = FloatArgumentType.getFloat(context, "value");
		Atmospheres.setValue(player, key, value);
		reply(context, "Atmosphere value " + key + " = " + value + " for " + player.getName().getString());
		return 1;
	}

	private static int stinger(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		String id = StringArgumentType.getString(context, "id");
		Atmospheres.stinger(player, id);
		reply(context, "Atmosphere stinger " + id + " fired for " + player.getName().getString());
		return 1;
	}

	private static int transition(CommandContext<CommandSourceStack> context, String id) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		Atmospheres.transition(player, id);
		reply(context, "Atmosphere transition " + (id == null ? "(entry)" : id) + " for " + player.getName().getString());
		return 1;
	}
}
