package com.yeyito.littlechemistry.crafting;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yeyito.littlechemistry.ai.judge.CraftJudging;
import com.yeyito.littlechemistry.crafting.judge.Goal;
import com.yeyito.littlechemistry.crafting.judge.GoalRegistry;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.List;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /littlechemistry goals} lists the world's goals; operators also get {@code /littlechemistry judge test
 * <suite>} (the scripted judge suite through the real model, results in the log and
 * {@code <world>/little-chemistry/judge-tests/}).
 */
final class CraftJudgeCommands {
	private CraftJudgeCommands() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> dispatcher.register(
				literal("littlechemistry")
						.then(literal("goals").executes(CraftJudgeCommands::listGoals))
						.then(literal("judge")
								.requires(source -> source.permissions().hasPermission(
										net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER))
								.then(literal("test")
										.then(argument("suite", StringArgumentType.word())
												.executes(CraftJudgeCommands::runSuite))))));
	}

	private static int listGoals(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		GoalRegistry goals = CraftJudging.goals(source.getServer());
		if (goals == null || goals.all().isEmpty()) {
			source.sendSuccess(() -> Component.literal("[Little Chemistry] No goals yet.").withStyle(ChatFormatting.GRAY), false);
			return 0;
		}
		List<Goal> sorted = new ArrayList<>(goals.all());
		sorted.sort((first, second) -> Boolean.compare(!first.open(), !second.open()));
		source.sendSuccess(() -> Component.literal("[Little Chemistry] Goals:").withStyle(ChatFormatting.GOLD), false);
		for (Goal goal : sorted) {
			MutableComponent line = Component.literal(goal.open() ? " • " : " ✓ ")
					.withStyle(goal.open() ? ChatFormatting.GOLD : ChatFormatting.GREEN)
					.append(Component.literal(goal.name()).withStyle(goal.open() ? ChatFormatting.WHITE : ChatFormatting.GRAY));
			if (!goal.station().isEmpty()) line.append(Component.literal(" @ " + goal.station()).withStyle(ChatFormatting.DARK_GRAY));
			if (!goal.description().isEmpty()) {
				line.append(Component.literal(" — " + goal.description()).withStyle(ChatFormatting.GRAY));
			}
			source.sendSuccess(() -> line, false);
		}
		return sorted.size();
	}

	private static int runSuite(CommandContext<CommandSourceStack> context) {
		String suite = StringArgumentType.getString(context, "suite");
		CommandSourceStack source = context.getSource();
		return CraftJudgeSuite.runInGame(source, suite);
	}
}
