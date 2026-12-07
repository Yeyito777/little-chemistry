package com.yeyito.littlechemistry.levelgen;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.yeyito.littlechemistry.dimension.DynamicDimensions;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * {@code /littlechemistry level}: generator stats, a map PNG of a realm's level rendered off the server thread, its
 * markers near you, and travel to an arrival point. Operators only.
 */
final class LevelCommands {
	private static final PermissionNode<Boolean> PERMISSION = PermissionNode.of(LevelHost.id("command.settings"));

	private LevelCommands() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> com.yeyito.littlechemistry.host.RuntimeCommands.register(dispatcher, root -> literal(root).then(literal("level")
						.requires(PermissionPredicates.require(PERMISSION, PermissionLevel.ADMINS))
						.then(literal("stats").executes(LevelCommands::stats))
						.then(literal("map").then(argument("realm", StringArgumentType.word())
								.executes(context -> map(context, null, null, 128))
								.then(argument("x", IntegerArgumentType.integer()).then(argument("z", IntegerArgumentType.integer())
										.executes(context -> map(context, IntegerArgumentType.getInteger(context, "x"),
												IntegerArgumentType.getInteger(context, "z"), 128))
										.then(argument("radius", IntegerArgumentType.integer(16, 512))
												.executes(context -> map(context, IntegerArgumentType.getInteger(context, "x"),
														IntegerArgumentType.getInteger(context, "z"),
														IntegerArgumentType.getInteger(context, "radius"))))))))
						.then(literal("markers").executes(context -> markers(context, null))
								.then(argument("kind", StringArgumentType.word())
										.executes(context -> markers(context, StringArgumentType.getString(context, "kind")))))
						.then(literal("go").then(argument("realm", StringArgumentType.word())
								.executes(context -> go(context, null))
								.then(argument("tag", StringArgumentType.word())
										.executes(context -> go(context, StringArgumentType.getString(context, "tag")))))))));
	}

	private static void reply(CommandContext<CommandSourceStack> context, String message) {
		context.getSource().sendSuccess(() -> Component.literal(message), false);
		LevelGenerators.LOGGER.info(message);
	}

	private static int stats(CommandContext<CommandSourceStack> context) {
		StringBuilder text = new StringBuilder("Generated levels:");
		boolean any = false;
		for (ServerLevel level : context.getSource().getServer().getAllLevels()) {
			if (!(level.getChunkSource().getGenerator() instanceof LevelChunkGenerator generator)) continue;
			LevelStats stats = generator.handle.stats();
			text.append("\n ").append(generator.realm()).append(": ").append(stats == null ? "no generator loaded" : stats.describe());
			any = true;
		}
		if (!any) text.append(" none");
		reply(context, text.toString());
		return 1;
	}

	private static ServerLevel level(CommandContext<CommandSourceStack> context, String realm) {
		ServerLevel level = DynamicDimensions.level(context.getSource().getServer(), realm);
		if (level == null || !(level.getChunkSource().getGenerator() instanceof LevelChunkGenerator)) return null;
		return level;
	}

	private static int map(CommandContext<CommandSourceStack> context, Integer x, Integer z, int radius) {
		String realm = StringArgumentType.getString(context, "realm");
		ServerLevel level = level(context, realm);
		if (level == null) {
			reply(context, "No live realm with a generated level: " + realm);
			return 0;
		}
		LevelChunkGenerator generator = (LevelChunkGenerator) level.getChunkSource().getGenerator();
		LevelBinding binding = generator.handle.current();
		if (binding == null) {
			reply(context, "Realm " + realm + " has no working level generator");
			return 0;
		}
		Vec3 at = context.getSource().getPosition();
		boolean here = context.getSource().getLevel() == level;
		int centerX = x != null ? x : here ? (int) Math.floor(at.x) : 0;
		int centerZ = z != null ? z : here ? (int) Math.floor(at.z) : 0;
		MinecraftServer server = context.getSource().getServer();
		Path directory = LevelHost.worldPath(server, "level-maps");
		String prefix = realm + "_" + centerX + "_" + centerZ;
		CommandSourceStack source = context.getSource();
		reply(context, "Rendering " + realm + " around " + centerX + ", " + centerZ + " (" + radius * 2 + " blocks)...");
		Thread.ofPlatform().daemon().name("Little Chemistry level map").start(() -> {
			String message;
			try {
				LevelPreview.Rendered rendered = LevelPreview.render(binding, centerX, centerZ, radius, directory, prefix);
				message = "Level map of " + realm + ": " + directory.resolve(prefix + "-map.png") + " (+ -slice, -detail). "
						+ rendered.report();
			} catch (Exception | LevelBudget.Exceeded failure) {
				message = "Level map of " + realm + " failed: " + failure;
			}
			String done = message;
			server.execute(() -> {
				source.sendSuccess(() -> Component.literal(done), false);
				LevelGenerators.LOGGER.info(done);
			});
		});
		return 1;
	}

	private static int markers(CommandContext<CommandSourceStack> context, String kind) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		if (!(player.level() instanceof ServerLevel level) || !LevelMarkers.isGenerated(level)) {
			reply(context, "Not in a generated level");
			return 0;
		}
		List<LevelMarker> found = LevelMarkers.near(level, player.blockPosition(), kind, 64);
		StringBuilder text = new StringBuilder(found.size() + " markers within 64 blocks:");
		for (int index = 0; index < Math.min(20, found.size()); index++) {
			LevelMarker marker = found.get(index);
			text.append("\n ").append(marker.kind()).append(marker.value().isEmpty() ? "" : " " + marker.value()).append(" at ")
					.append(marker.x()).append(' ').append(marker.y()).append(' ').append(marker.z());
		}
		reply(context, text.toString());
		return 1;
	}

	private static int go(CommandContext<CommandSourceStack> context, String tag) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		String realm = StringArgumentType.getString(context, "realm");
		ServerLevel level = level(context, realm);
		if (level == null) {
			reply(context, "No live realm with a generated level: " + realm);
			return 0;
		}
		BlockPos near = player.level() == level ? player.blockPosition() : BlockPos.ZERO;
		BlockPos arrival = LevelMarkers.arrival(level, near, tag);
		if (arrival == null) {
			reply(context, "No arrival point" + (tag == null ? "" : " tagged " + tag) + " near " + near.toShortString());
			return 0;
		}
		player.teleport(new TeleportTransition(level, Vec3.atBottomCenterOf(arrival), Vec3.ZERO, player.getYRot(), player.getXRot(),
				Set.of(), TeleportTransition.DO_NOTHING));
		reply(context, "Arrived at " + arrival.toShortString() + " in " + realm);
		return 1;
	}
}
