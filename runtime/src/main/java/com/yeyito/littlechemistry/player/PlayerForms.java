package com.yeyito.littlechemistry.player;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import com.yeyito.littlechemistry.content.DynamicPlayerForms;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** Bootstrap for player forms: the synced player attachment and {@code /littlechemistry form ...}. */
public final class PlayerForms {
	private static final PermissionNode<Boolean> FORM_PERMISSION = PermissionNode.of(Engine.id("command.form"));

	private PlayerForms() {
	}

	public static void init() {
		PlayerFormData.register();
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> com.yeyito.littlechemistry.host.RuntimeCommands.register(dispatcher, root -> literal(root).then(literal("form")
						.requires(PermissionPredicates.require(FORM_PERMISSION, PermissionLevel.ADMINS))
						.then(literal("list").executes(PlayerForms::list)
								.then(argument("targets", EntityArgument.players()).executes(PlayerForms::list)))
						.then(literal("grant").then(argument("targets", EntityArgument.players())
								.then(argument("content", StringArgumentType.word()).suggests((context, builder) ->
												SharedSuggestionProvider.suggest(formNames(), builder))
										.executes(context -> grant(context, 0))
										.then(argument("seconds", IntegerArgumentType.integer(1, 86_400))
												.executes(context -> grant(context,
														IntegerArgumentType.getInteger(context, "seconds") * 20))))))
						.then(literal("revoke").then(argument("targets", EntityArgument.players())
								.then(literal("all").executes(PlayerForms::revokeAll))
								.then(argument("content", StringArgumentType.word()).suggests((context, builder) ->
												SharedSuggestionProvider.suggest(formNames(), builder))
										.executes(PlayerForms::revoke)))))));
	}

	private static List<String> formNames() {
		List<String> names = new ArrayList<>();
		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
			if (definition.playerForm() != null) names.add(definition.name());
		}
		return names;
	}

	private static Collection<ServerPlayer> targets(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		try {
			return EntityArgument.getPlayers(context, "targets");
		} catch (IllegalArgumentException absent) {
			return List.of(context.getSource().getPlayerOrException());
		}
	}

	private static int list(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		for (ServerPlayer player : targets(context)) {
			List<String> lines = new ArrayList<>();
			for (ActiveForm form : PlayerFormRuntime.state(player).active()) {
				long left = DynamicPlayerForms.grantTicksLeft(player, form.name());
				lines.add(form.name() + (form.granted() ? left < 0 ? " (granted)" : " (granted, " + left / 20 + " s left)"
						: " (equipment)"));
			}
			context.getSource().sendSuccess(() -> Component.literal(player.getPlainTextName() + ": "
					+ (lines.isEmpty() ? "no forms" : String.join(", ", lines))), false);
		}
		return 1;
	}

	private static int grant(CommandContext<CommandSourceStack> context, int ticks) throws CommandSyntaxException {
		String content = StringArgumentType.getString(context, "content");
		int count = 0;
		for (ServerPlayer player : targets(context)) {
			try {
				DynamicPlayerForms.grant(player, content, ticks);
				count++;
			} catch (IllegalArgumentException invalid) {
				context.getSource().sendFailure(Component.literal(invalid.getMessage()));
				return 0;
			}
		}
		int granted = count;
		context.getSource().sendSuccess(() -> Component.literal("Granted " + content + " to " + granted + " player(s)"
				+ (ticks > 0 ? " for " + ticks / 20 + " s" : "")), true);
		return granted;
	}

	private static int revoke(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String content = StringArgumentType.getString(context, "content");
		int count = 0;
		for (ServerPlayer player : targets(context)) if (DynamicPlayerForms.revoke(player, content)) count++;
		int revoked = count;
		context.getSource().sendSuccess(() -> Component.literal("Revoked " + content + " from " + revoked + " player(s)"), true);
		return revoked;
	}

	private static int revokeAll(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		int count = 0;
		for (ServerPlayer player : targets(context)) {
			DynamicPlayerForms.revokeAll(player);
			count++;
		}
		int revoked = count;
		context.getSource().sendSuccess(() -> Component.literal("Revoked every granted form from " + revoked + " player(s)"),
				true);
		return revoked;
	}
}
