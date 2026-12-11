package com.yeyito.littlechemistry.modifier;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.yeyito.littlechemistry.host.RuntimeCommands;
import com.yeyito.littlechemistry.runtime.Engine;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.Locale;
import java.util.function.Predicate;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /<root> modifier apply|remove|clear|item|list|show|stats}: admin tools for modifiers (tests, events, a spell
 * prototype before it is code).
 */
final class ModifierCommands {
	private static final Predicate<CommandSourceStack> ADMIN = PermissionPredicates.require(
			PermissionNode.of(Engine.id("command.modifiers")), net.minecraft.server.permissions.PermissionLevel.ADMINS);
	private static final SuggestionProvider<CommandSourceStack> IDS = (context, builder) ->
			SharedSuggestionProvider.suggest(Modifiers.all().stream().map(DynamicModifierSpec::id), builder);

	private ModifierCommands() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
				RuntimeCommands.register(dispatcher, root -> literal(root).then(literal("modifier").requires(ADMIN)
						.then(literal("apply").then(argument("targets", EntityArgument.entities())
								.then(argument("id", StringArgumentType.word()).suggests(IDS)
										.executes(context -> apply(context, 1, 0))
										.then(argument("stacks", IntegerArgumentType.integer(1, 16))
												.executes(context -> apply(context, IntegerArgumentType.getInteger(context, "stacks"), 0))
												.then(argument("seconds", IntegerArgumentType.integer(0, 86400))
														.executes(context -> apply(context,
																IntegerArgumentType.getInteger(context, "stacks"),
																IntegerArgumentType.getInteger(context, "seconds") * 20)))))))
						.then(literal("remove").then(argument("targets", EntityArgument.entities())
								.then(argument("id", StringArgumentType.word()).suggests(IDS)
										.executes(ModifierCommands::remove))))
						.then(literal("clear").then(argument("targets", EntityArgument.entities())
								.executes(ModifierCommands::clear)))
						.then(literal("item").then(argument("id", StringArgumentType.word()).suggests(IDS)
								.executes(context -> item(context, 1))
								.then(argument("stacks", IntegerArgumentType.integer(1, 16))
										.executes(context -> item(context, IntegerArgumentType.getInteger(context, "stacks"))))))
						.then(literal("list").executes(ModifierCommands::list))
						.then(literal("show").then(argument("target", EntityArgument.entity()).executes(ModifierCommands::show)))
						.then(literal("stats").executes(ModifierCommands::stats)))));
	}

	private static int apply(CommandContext<CommandSourceStack> context, int stacks, int ticks) throws CommandSyntaxException {
		String id = StringArgumentType.getString(context, "id");
		int count = 0;
		for (Entity entity : EntityArgument.getEntities(context, "targets")) {
			if (entity instanceof LivingEntity living && Modifiers.apply(living, id, stacks, ticks == 0 ? 0 : ticks)) count++;
		}
		int applied = count;
		if (applied == 0) {
			context.getSource().sendFailure(Component.literal("No target takes '" + id + "'"));
			return 0;
		}
		context.getSource().sendSuccess(() -> Component.literal("Applied " + id + " to " + applied), true);
		return applied;
	}

	private static int remove(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		String id = StringArgumentType.getString(context, "id");
		int count = 0;
		for (Entity entity : EntityArgument.getEntities(context, "targets")) {
			if (entity instanceof LivingEntity living && Modifiers.remove(living, id)) count++;
		}
		int removed = count;
		context.getSource().sendSuccess(() -> Component.literal("Removed " + id + " from " + removed), true);
		return removed;
	}

	private static int clear(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		int count = 0;
		for (Entity entity : EntityArgument.getEntities(context, "targets")) {
			if (entity instanceof LivingEntity living) count += Modifiers.clear(living, null);
		}
		int cleared = count;
		context.getSource().sendSuccess(() -> Component.literal("Cleared " + cleared + " modifiers"), true);
		return cleared;
	}

	private static int item(CommandContext<CommandSourceStack> context, int stacks) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		ItemStack held = player.getMainHandItem();
		String id = StringArgumentType.getString(context, "id");
		if (!Modifiers.apply(held, id, stacks, 0)) {
			context.getSource().sendFailure(Component.literal("The held item does not take '" + id + "'"));
			return 0;
		}
		context.getSource().sendSuccess(() -> Component.literal("Applied " + id + " to ").append(held.getHoverName()), true);
		return 1;
	}

	private static int list(CommandContext<CommandSourceStack> context) {
		for (ModifierRegistry.Known known : ModifierRegistry.all()) {
			DynamicModifierSpec spec = known.spec();
			String from = known.invented() ? known.owner().name() : known.host();
			context.getSource().sendSuccess(() -> Component.empty().append(Modifiers.name(spec, 1))
					.append(Component.literal(" " + spec.id() + " (" + spec.polarity().serializedName() + ", " + from
							+ ")").withStyle(ChatFormatting.GRAY)), false);
		}
		return ModifierRegistry.all().size();
	}

	private static int show(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		Entity entity = EntityArgument.getEntity(context, "target");
		ModifierData data = Modifiers.data(entity);
		context.getSource().sendSuccess(() -> Component.literal(entity.getDisplayName().getString() + ": "
				+ (data.isEmpty() ? "no modifiers" : data.list().stream().map(entry -> entry.id() + " x" + entry.stacks()
						+ (entry.permanent() ? "" : " until " + entry.until())).toList())), false);
		return data.list().size();
	}

	private static int stats(CommandContext<CommandSourceStack> context) {
		int bearers = 0;
		for (ServerLevel level : context.getSource().getServer().getAllLevels()) bearers += ModifierEngine.tracked(level);
		double ms = ModifierEngine.averageTickNanos() / 1_000_000.0;
		int total = bearers;
		context.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
				"Modifier bearers ticking: %d; engine time %.3f ms per server tick (average since last stats)", total, ms)),
				false);
		return total;
	}
}
