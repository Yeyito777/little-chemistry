package com.yeyito.littlechemistry.space;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yeyito.littlechemistry.LittleChemistry;
import com.yeyito.littlechemistry.network.SpaceEndingPayload;
import com.yeyito.littlechemistry.network.SpacePlanetPayload;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * Space on the server: grants "Reach Space" to players at y >= 1,000,000 in the overworld (server authoritative), starts
 * their ending once, serves the planet map, and offers {@code /littlechemistry space credits} to replay the ending.
 */
public final class SpaceServer {
	public static final Identifier REACH_SPACE = LittleChemistry.id("little_chemistry/reach_space");
	private static final String CRITERION = "reached";
	private static final PermissionNode<Boolean> THRUST_PERMISSION = PermissionNode.of(
			LittleChemistry.id("command.space_thrust"));
	/** Test rockets: target vertical speed in blocks per tick for players under {@code /littlechemistry space thrust}. */
	private static final Map<UUID, Double> THRUST = new ConcurrentHashMap<>();
	private static final Map<UUID, Double> THRUST_SPEED = new ConcurrentHashMap<>();

	private SpaceServer() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().registerLarge(
				SpacePlanetPayload.TYPE, SpacePlanetPayload.CODEC, SpacePlanetPayload.MAX_BYTES);
		PayloadTypeRegistry.clientboundPlay().registerLarge(SpaceEndingPayload.TYPE, SpaceEndingPayload.CODEC, 64 * 1024);
		ServerLifecycleEvents.SERVER_STARTED.register(PlanetMap::start);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			PlanetMap.stop(server);
			THRUST.clear();
			THRUST_SPEED.clear();
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> PlanetMap.sendTo(handler.getPlayer()));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			THRUST.remove(handler.getPlayer().getUUID());
			THRUST_SPEED.remove(handler.getPlayer().getUUID());
		});
		ServerTickEvents.END_SERVER_TICK.register(SpaceServer::tick);
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> dispatcher.register(
				literal("littlechemistry").then(literal("space")
						.then(literal("credits").executes(SpaceServer::replayCredits))
						.then(literal("thrust")
								.requires(PermissionPredicates.require(THRUST_PERMISSION, PermissionLevel.ADMINS))
								.then(argument("blocksPerTick", DoubleArgumentType.doubleArg(-5000, 5000))
										.executes(SpaceServer::thrust))))));
	}

	private static void tick(MinecraftServer server) {
		if (!THRUST.isEmpty()) tickThrust(server);
		if (server.getTickCount() % 10 != 0) return;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean overworld = player.level().dimension() == Level.OVERWORLD;
			if (SpaceAltitude.reachesSpace(overworld, player.getY(), player.isSpectator())) {
				reachSpace(server, player);
			}
		}
	}

	/** Awards the advancement; the first time it completes for a player, their ending plays. */
	static void reachSpace(MinecraftServer server, ServerPlayer player) {
		AdvancementHolder advancement = server.getAdvancements().get(REACH_SPACE);
		if (advancement == null) return;
		if (player.getAdvancements().getOrStartProgress(advancement).isDone()) return;
		if (player.getAdvancements().award(advancement, CRITERION)) {
			LittleChemistry.LOGGER.info("{} reached space", player.getPlainTextName());
			sendEnding(server, player, false);
		}
	}

	private static void sendEnding(MinecraftServer server, ServerPlayer player, boolean replay) {
		if (!ServerPlayNetworking.canSend(player, SpaceEndingPayload.TYPE)) return;
		List<SpaceCredits.Candidate> candidates = InventionCredits.candidates(server);
		List<SpaceCredits.Invention> chosen = SpaceCredits.select(candidates);
		ServerPlayNetworking.send(player, new SpaceEndingPayload(chosen, replay, candidates.size()));
	}

	private static int replayCredits(CommandContext<CommandSourceStack> context) {
		ServerPlayer player = context.getSource().getPlayer();
		if (player == null) return 0;
		AdvancementHolder advancement = context.getSource().getServer().getAdvancements().get(REACH_SPACE);
		if (advancement == null || !player.getAdvancements().getOrStartProgress(advancement).isDone()) {
			context.getSource().sendFailure(Component.literal("Reach space first."));
			return 0;
		}
		sendEnding(context.getSource().getServer(), player, true);
		return 1;
	}

	/** Test rocket: drives the player's vertical speed toward a target, like a generated rocket's server behavior. */
	private static int thrust(CommandContext<CommandSourceStack> context) {
		ServerPlayer player = context.getSource().getPlayer();
		if (player == null) return 0;
		double speed = DoubleArgumentType.getDouble(context, "blocksPerTick");
		if (speed == 0) {
			THRUST.remove(player.getUUID());
			THRUST_SPEED.remove(player.getUUID());
		} else {
			THRUST.put(player.getUUID(), speed);
			THRUST_SPEED.putIfAbsent(player.getUUID(), 0.0);
		}
		return 1;
	}

	private static void tickThrust(MinecraftServer server) {
		for (Map.Entry<UUID, Double> entry : THRUST.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || player.isDeadOrDying()) {
				THRUST.remove(entry.getKey());
				THRUST_SPEED.remove(entry.getKey());
				continue;
			}
			double target = entry.getValue();
			double current = THRUST_SPEED.getOrDefault(entry.getKey(), 0.0);
			double step = Math.max(0.5, Math.abs(target) / 40.0);
			current = target > current ? Math.min(target, current + step) : Math.max(target, current - step);
			THRUST_SPEED.put(entry.getKey(), current);
			player.setDeltaMovement(new Vec3(0, current, 0));
			player.resetFallDistance();
			player.connection.send(new ClientboundSetEntityMotionPacket(player));
		}
	}
}
