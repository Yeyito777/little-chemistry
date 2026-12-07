package com.yeyito.littlechemistry.food;

import com.yeyito.littlechemistry.gameplay.mixin.FoodDataAccessor;
import com.yeyito.littlechemistry.network.FoodStatsPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sends each modded client its saturation, exhaustion and the natural regeneration rule for the food HUD. Saturation
 * and the rule go out as soon as they change; exhaustion creeps with every step, so it waits at least
 * {@link #EXHAUSTION_INTERVAL} ticks between sends. Players without the mod are skipped.
 */
public final class FoodStatsSync {
	private static final int EXHAUSTION_INTERVAL = 5;
	private static final Map<UUID, Sent> SENT = new ConcurrentHashMap<>();

	private record Sent(float saturation, float exhaustion, boolean naturalRegeneration, int tick) {
	}

	private FoodStatsSync() {
	}

	public static void register() {
		PayloadTypeRegistry.clientboundPlay().register(FoodStatsPayload.TYPE, FoodStatsPayload.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(FoodStatsSync::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> SENT.remove(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> SENT.clear());
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!ServerPlayNetworking.canSend(player, FoodStatsPayload.TYPE)) continue;
			FoodData food = player.getFoodData();
			float saturation = food.getSaturationLevel();
			float exhaustion = ((FoodDataAccessor) food).littleChemistry$exhaustion();
			boolean regeneration = player.level().getGameRules().get(GameRules.NATURAL_HEALTH_REGENERATION);
			Sent last = SENT.get(player.getUUID());
			boolean due = last == null
					|| last.saturation() != saturation
					|| last.naturalRegeneration() != regeneration
					|| last.exhaustion() != exhaustion && now - last.tick() >= EXHAUSTION_INTERVAL;
			if (!due) continue;
			ServerPlayNetworking.send(player, new FoodStatsPayload(saturation, exhaustion, regeneration));
			SENT.put(player.getUUID(), new Sent(saturation, exhaustion, regeneration, now));
		}
	}
}
