package com.yeyito.littlechemistry.dimension;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.content.DynamicContentDefinition;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.Locale;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /littlechemistry dimension}: list realms, travel to one or home, delete one, stats, and a chunk generation bench (ms per
 * new chunk in a realm against the overworld). Operators only.
 */
final class RealmCommands {
	private static final PermissionNode<Boolean> PERMISSION = PermissionNode.of(Engine.id("command.settings"));

	private RealmCommands() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> com.yeyito.littlechemistry.host.RuntimeCommands.register(dispatcher, root -> literal(root).then(literal("dimension")
						.requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
						.then(literal("list").executes(RealmCommands::list))
						.then(literal("stats").executes(RealmCommands::stats))
						.then(literal("home").executes(RealmCommands::home))
						.then(literal("tp").then(argument("realm", StringArgumentType.word()).executes(RealmCommands::tp)))
						.then(literal("delete").then(argument("realm", StringArgumentType.word()).executes(RealmCommands::delete)))
						.then(literal("bench").then(argument("realm", StringArgumentType.word())
								.then(argument("chunks", IntegerArgumentType.integer(1, 256)).executes(RealmCommands::bench)))))));
	}

	private static void reply(CommandContext<CommandSourceStack> context, String message) {
		context.getSource().sendSuccess(() -> Component.literal(message), false);
		Engine.LOGGER.info(message);
	}

	private static int list(CommandContext<CommandSourceStack> context) {
		StringBuilder text = new StringBuilder("Realms:");
		for (DynamicContentDefinition definition : DynamicDimensions.realms()) {
			DynamicDimensionSpec spec = definition.dimension();
			ServerLevel level = DynamicDimensions.level(context.getSource().getServer(), definition.name());
			text.append(String.format(Locale.ROOT, "\n %s: %s, carrier %d, %d biomes, %s%s", definition.name(),
					spec.terrain().style().name().toLowerCase(Locale.ROOT), spec.slot(), spec.biomes().size(),
					level == null ? "not loaded" : level.players().size() + " players",
					spec.portal() == null ? "" : ", portal frame " + spec.portal().frame()));
		}
		if (DynamicDimensions.realms().isEmpty()) text.append(" none");
		reply(context, text.toString());
		return 1;
	}

	private static int stats(CommandContext<CommandSourceStack> context) {
		reply(context, DynamicDimensions.STATS.describe());
		return 1;
	}

	private static int home(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		reply(context, DynamicDimensions.returnHome(player) ? "Back home" : "Not in a realm");
		return 1;
	}

	private static int tp(CommandContext<CommandSourceStack> context) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		String realm = StringArgumentType.getString(context, "realm");
		reply(context, DynamicDimensions.teleport(player, realm) ? "Travelled to " + realm : "No live realm " + realm);
		return 1;
	}

	/** Deletes the content that opens a realm (its players are sent home and its files archived). */
	private static int delete(CommandContext<CommandSourceStack> context) {
		String realm = StringArgumentType.getString(context, "realm");
		var manager = com.yeyito.littlechemistry.content.DynamicContentManager.active();
		if (manager == null || DynamicDimensions.catalogByName().get(realm) == null
				|| DynamicDimensions.catalogByName().get(realm).dimension() == null) {
			reply(context, "No realm " + realm);
			return 0;
		}
		try {
			manager.delete(java.util.List.of(realm));
			reply(context, "Deleted realm " + realm);
			return 1;
		} catch (Exception failure) {
			reply(context, "Could not delete " + realm + ": " + failure.getMessage());
			return 0;
		}
	}

	/** Generates {@code chunks} new chunks (a square far from anything loaded) in the realm and in the overworld. */
	private static int bench(CommandContext<CommandSourceStack> context) {
		var server = context.getSource().getServer();
		String realm = StringArgumentType.getString(context, "realm");
		int chunks = IntegerArgumentType.getInteger(context, "chunks");
		ServerLevel level = DynamicDimensions.level(server, realm);
		if (level == null) {
			reply(context, "No live realm " + realm);
			return 0;
		}
		// A random square each run, so neither level reads back chunks an earlier bench (or boot) already saved.
		int base = 20_000 + java.util.concurrent.ThreadLocalRandom.current().nextInt(20_000) * 64;
		double realmMs = generate(level, base, chunks);
		double overworldMs = generate(server.overworld(), base, chunks);
		String message = String.format(Locale.ROOT, "Chunk generation, %d new chunks each: realm %s %.1f ms/chunk, "
				+ "overworld %.1f ms/chunk (wall time on the server thread, workers included)", chunks, realm, realmMs, overworldMs);
		DynamicDimensions.STATS.lastBench = message;
		reply(context, message);
		return 1;
	}

	private static double generate(ServerLevel level, int base, int chunks) {
		int side = (int) Math.ceil(Math.sqrt(chunks));
		long started = System.nanoTime();
		int made = 0;
		for (int index = 0; index < chunks; index++) {
			level.getChunk(base + index % side, base + index / side, ChunkStatus.FULL, true);
			made++;
		}
		return (System.nanoTime() - started) / 1_000_000.0 / Math.max(1, made);
	}
}
