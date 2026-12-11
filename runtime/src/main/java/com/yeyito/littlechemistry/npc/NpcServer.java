package com.yeyito.littlechemistry.npc;

import com.yeyito.littlechemistry.runtime.RuntimeStorage;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.yeyito.littlechemistry.runtime.Engine;
import com.yeyito.littlechemistry.network.NpcChatActionPayload;
import com.yeyito.littlechemistry.network.NpcChatPayload;
import com.yeyito.littlechemistry.host.Capability;
import com.yeyito.littlechemistry.host.LcRuntime;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.permission.v1.PermissionNode;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.UUID;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/**
 * Server side of talking NPCs: networking, lifecycle, and {@code /lcnpc}. Players use {@code /lcnpc talk},
 * {@code say <text>} and {@code end} as a text alternative to the chat screen; administrators get {@code stats},
 * {@code list}, {@code forget} and {@code reload}.
 */
public final class NpcServer {
	private static final PermissionNode<Boolean> ADMIN = PermissionNode.of(Engine.id("command.npc"));
	private static volatile NpcConversations active;
	private static volatile ExocortexNpcModel model;

	private NpcServer() {
	}

	public static NpcConversations active() {
		return active;
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(NpcChatPayload.TYPE, NpcChatPayload.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(NpcChatActionPayload.TYPE, NpcChatActionPayload.CODEC);
		Path config = RuntimeStorage.configDir().resolve("npcs.json");
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			// No host offers talking NPCs: no chat engine, model or config; their entities stay silent creatures.
			if (!LcRuntime.offers(Capability.NPC)) return;
			ExocortexNpcModel exocortex = new ExocortexNpcModel(() -> {
				NpcConversations current = active;
				return current == null ? NpcConfig.DEFAULTS : current.config();
			});
			model = exocortex;
			active = new NpcConversations(server, exocortex, config);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			NpcConversations conversations = active;
			active = null;
			if (conversations != null) conversations.shutdown();
			ExocortexNpcModel exocortex = model;
			model = null;
			if (exocortex != null) Thread.ofVirtual().start(exocortex::shutdown);
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			NpcConversations conversations = active;
			if (conversations != null) conversations.tick();
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			NpcConversations conversations = active;
			if (conversations != null) conversations.playerLeft(handler.getPlayer());
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (NpcSpeech.isStaleBubble(entity)) {
				entity.discard();
				return;
			}
			NpcConversations conversations = active;
			if (conversations != null) conversations.onEntityLoad(entity);
		});
		ServerPlayNetworking.registerGlobalReceiver(NpcChatActionPayload.TYPE, (payload, context) -> {
			NpcConversations conversations = active;
			ServerPlayer player = context.player();
			if (conversations == null) return;
			switch (payload.kind()) {
				case NpcChatActionPayload.OPEN -> {
					Entity entity = player.level().getEntity(payload.entityId());
					if (entity != null) conversations.open(player, entity);
				}
				case NpcChatActionPayload.SAY -> conversations.say(player, payload.text());
				case NpcChatActionPayload.TRADE -> conversations.trade(player, payload.text());
				case NpcChatActionPayload.CLOSE -> conversations.closeFor(player, payload.entityId());
				default -> {
				}
			}
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, environment) -> {
			if (LcRuntime.offers(Capability.NPC)) registerCommand(dispatcher);
		});
	}

	private static void registerCommand(com.mojang.brigadier.CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(
				literal("lcnpc")
						.then(literal("talk").executes(NpcServer::talk))
						.then(literal("say").then(argument("text", StringArgumentType.greedyString())
								.executes(context -> {
									NpcConversations conversations = require(context);
									ServerPlayer player = context.getSource().getPlayerOrException();
									if (conversations != null && !conversations.isTalking(player)) talk(context);
									if (conversations != null) {
										conversations.say(player, StringArgumentType.getString(context, "text"));
									}
									return 1;
								})))
						.then(literal("trade").then(argument("id", StringArgumentType.word()).executes(context -> {
							NpcConversations conversations = require(context);
							if (conversations != null) conversations.trade(context.getSource().getPlayerOrException(),
									StringArgumentType.getString(context, "id"));
							return 1;
						})))
						.then(literal("end").executes(context -> {
							NpcConversations conversations = require(context);
							if (conversations != null) conversations.closeFor(context.getSource().getPlayerOrException(), -1);
							return 1;
						}))
						.then(literal("stats").requires(PermissionPredicates.require(ADMIN, PermissionLevel.ADMINS))
								.executes(context -> {
									NpcConversations conversations = require(context);
									if (conversations == null) return 0;
									context.getSource().sendSuccess(() -> Component.literal(conversations.stats()), false);
									return 1;
								}))
						.then(literal("list").requires(PermissionPredicates.require(ADMIN, PermissionLevel.ADMINS))
								.executes(context -> {
									NpcConversations conversations = require(context);
									if (conversations == null) return 0;
									var open = conversations.describeOpen();
									context.getSource().sendSuccess(() -> Component.literal(open.isEmpty()
											? "No open NPC conversations" : String.join("\n", open)), false);
									return open.size();
								}))
						.then(literal("reload").requires(PermissionPredicates.require(ADMIN, PermissionLevel.ADMINS))
								.executes(context -> {
									NpcConversations conversations = require(context);
									if (conversations == null) return 0;
									conversations.reloadConfig();
									context.getSource().sendSuccess(() -> Component.literal("NPC chat settings: "
											+ conversations.config().toJson()), false);
									return 1;
								}))
						.then(literal("forget").requires(PermissionPredicates.require(ADMIN, PermissionLevel.ADMINS))
								.then(literal("all").executes(context -> forget(context, null)))
								.then(argument("player", EntityArgument.player()).executes(context ->
										forget(context, EntityArgument.getPlayer(context, "player").getUUID())))));
	}

	private static NpcConversations require(CommandContext<CommandSourceStack> context) {
		NpcConversations conversations = active;
		if (conversations == null) context.getSource().sendFailure(Component.literal("NPC chat is not running"));
		return conversations;
	}

	/** Opens a conversation with the nearest talking NPC the player can reach. */
	private static int talk(CommandContext<CommandSourceStack> context)
			throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		NpcConversations conversations = require(context);
		if (conversations == null) return 0;
		ServerPlayer player = context.getSource().getPlayerOrException();
		double range = conversations.config().maxDistance();
		Entity nearest = player.level().getEntities(player, new AABB(player.blockPosition()).inflate(range),
						NpcConversations::canTalk).stream()
				.min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
		if (nearest == null || !conversations.open(player, nearest)) {
			context.getSource().sendFailure(Component.literal("No one to talk to nearby"));
			return 0;
		}
		return 1;
	}

	private static int forget(CommandContext<CommandSourceStack> context, UUID player) {
		NpcConversations conversations = require(context);
		if (conversations == null) return 0;
		int removed = conversations.memory().forget(null, player);
		conversations.memory().save();
		context.getSource().sendSuccess(() -> Component.literal("Forgot " + removed + " NPC memories"), true);
		return removed;
	}
}
