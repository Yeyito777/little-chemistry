package com.yeyito.littlechemistry.crafting.judge;

import com.yeyito.littlechemistry.network.CraftGoalsPayload;
import com.yeyito.littlechemistry.network.CraftRequestPayload;
import com.yeyito.littlechemistry.network.CraftVerdictPayload;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The judge's wire: players' request texts per open menu, and the menu verdict and goal list sent back. Registered by
 * the runtime whether or not a host judges.
 */
public final class JudgeNetworking {
	private static final Map<UUID, Intent> INTENTS = new ConcurrentHashMap<>();
	private static boolean registered;

	private JudgeNetworking() {
	}

	private record Intent(int containerId, String text) {
	}

	public static synchronized void register() {
		if (registered) return;
		registered = true;
		PayloadTypeRegistry.serverboundPlay().register(CraftRequestPayload.TYPE, CraftRequestPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(CraftVerdictPayload.TYPE, CraftVerdictPayload.CODEC);
		PayloadTypeRegistry.clientboundPlay().registerLarge(CraftGoalsPayload.TYPE, CraftGoalsPayload.CODEC, 1 << 20);
		ServerPlayNetworking.registerGlobalReceiver(CraftRequestPayload.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			int open = player.containerMenu.containerId;
			if (payload.containerId() != open) return;
			INTENTS.put(player.getUUID(), new Intent(open, JudgeText.request(payload.text())));
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> INTENTS.remove(handler.player.getUUID()));
	}

	/** What the player last typed for the menu {@code containerId} (empty: nothing, surprise mode). */
	public static String request(ServerPlayer player, int containerId) {
		Intent intent = INTENTS.get(player.getUUID());
		return intent != null && intent.containerId() == containerId ? intent.text() : "";
	}

	/** Sets the request as if the player typed it (tests, commands, host UIs of their own). */
	public static void setRequest(ServerPlayer player, int containerId, String text) {
		INTENTS.put(player.getUUID(), new Intent(containerId, JudgeText.request(text)));
	}

	public static void sendView(ServerPlayer player, int containerId, JudgeView view) {
		if (ServerPlayNetworking.canSend(player, CraftVerdictPayload.TYPE)) {
			ServerPlayNetworking.send(player, new CraftVerdictPayload(containerId, view));
		}
	}

	public static void sendGoals(ServerPlayer player, List<GoalView> goals) {
		if (ServerPlayNetworking.canSend(player, CraftGoalsPayload.TYPE)) {
			ServerPlayNetworking.send(player, new CraftGoalsPayload(goals));
		}
	}
}
