package com.yeyito.littlechemistry.progression;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicContentCatalog;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;

import java.util.Arrays;
import java.util.Map;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * Admin view of progression: {@code /littlechemistry progression} lists what each invention adds,
 * {@code progression player <target>} shows a player's quests and counters, and {@code progression quest
 * start|complete|reset <target> <key>} drives a quest by hand.
 */
final class ProgressionCommands {
	private static final PermissionNode<Boolean> PERMISSION = PermissionNode.of(Engine.id("command.progression"));

	private ProgressionCommands() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) ->
				com.yeyito.littlechemistry.host.RuntimeCommands.register(dispatcher, root -> {
					var progression = literal("progression")
							.requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
							.executes(ProgressionCommands::summary)
							.then(literal("player").then(argument("target", EntityArgument.player())
									.executes(ProgressionCommands::player)));
					if (PersonalQuests.offered()) {
						progression.then(literal("quest")
								.then(questAction("start"))
								.then(questAction("complete"))
								.then(questAction("reset")));
					}
					return literal(root).then(progression);
				}));
	}

	private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> questAction(String action) {
		return literal(action).then(argument("target", EntityArgument.player())
				.then(argument("quest", StringArgumentType.greedyString())
						.suggests((context, builder) -> SharedSuggestionProvider.suggest(
								ProgressionIndex.current().quests().keySet(), builder))
						.executes(context -> quest(context, action))));
	}

	private static int summary(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		int count = 0;
		for (DynamicContentDefinition definition : DynamicContentCatalog.definitions()) {
			DynamicProgressionSpec spec = definition.progression();
			if (spec == null) continue;
			count++;
			String line = definition.name() + ": " + spec.trades().size() + " trades"
					+ (spec.profession() == null ? "" : ", profession " + spec.profession().name())
					+ ", " + spec.loot().size() + " loot, " + spec.advancements().size() + " advancements"
					+ (PersonalQuests.offered() ? ", " + spec.quests().size() + " quests" : "");
			source.sendSuccess(() -> Component.literal(line), false);
			for (String detail : ProgressionDescriptions.summary(spec, definition.name())) {
				source.sendSuccess(() -> Component.literal("  " + detail), false);
			}
		}
		int total = count;
		source.sendSuccess(() -> Component.literal(total + " inventions with progression; "
				+ ProgressionIndex.current().advancements().size() + " advancements"
				+ (PersonalQuests.offered() ? ", " + ProgressionIndex.current().quests().size() + " quests" : "")
				+ " indexed"), false);
		return count;
	}

	private static int player(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = EntityArgument.getPlayer(context, "target");
		CommandSourceStack source = context.getSource();
		PlayerProgress state = ProgressionPlayers.state(player);
		ProgressionIndex index = ProgressionIndex.current();
		boolean quests = PersonalQuests.offered();
		if (quests) {
			source.sendSuccess(() -> Component.literal(player.getName().getString() + ": " + state.quests.size() + " quests"), false);
		}
		for (Map.Entry<String, PlayerProgress.Quest> entry : quests ? state.quests.entrySet()
				: java.util.Set.<Map.Entry<String, PlayerProgress.Quest>>of()) {
			ProgressionIndex.QuestEntry quest = index.quests().get(entry.getKey());
			String title = quest == null ? "(deleted)" : quest.quest().title();
			String line = "  " + entry.getKey() + " \"" + title + "\" " + (entry.getValue().complete ? "complete" : "active")
					+ " " + Arrays.toString(entry.getValue().counts());
			source.sendSuccess(() -> Component.literal(line), false);
		}
		for (ProgressionIndex.AdvancementEntry advancement : index.advancements().values()) {
			String line = "  advancement " + advancement.id() + " "
					+ (ProgressionAdvancements.has(player, advancement.id()) ? "done" : "not yet")
					+ (state.counters.containsKey(advancement.id().toString())
							? " (" + state.counters.get(advancement.id().toString()) + ")" : "");
			source.sendSuccess(() -> Component.literal(line), false);
		}
		return state.quests.size();
	}

	private static int quest(CommandContext<CommandSourceStack> context, String action) throws CommandSyntaxException {
		ServerPlayer player = EntityArgument.getPlayer(context, "target");
		String key = StringArgumentType.getString(context, "quest");
		CommandSourceStack source = context.getSource();
		ProgressionIndex.QuestEntry entry = ProgressionIndex.current().quests().get(key);
		if (entry == null) {
			source.sendFailure(Component.literal("No quest " + key));
			return 0;
		}
		PlayerProgress state = ProgressionPlayers.state(player);
		switch (action) {
			case "start" -> ProgressionPlayers.start(player, state, entry);
			case "complete" -> ProgressionPlayers.complete(player, state, entry);
			default -> {
				state.quests.remove(key);
				state.dirty = true;
			}
		}
		source.sendSuccess(() -> Component.literal(action + " " + key + " for " + player.getName().getString()), true);
		return 1;
	}
}
