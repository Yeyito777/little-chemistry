package com.yeyito.littlechemistry.client.food;

import com.yeyito.littlechemistry.network.FoodStatsPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ClientTooltipComponentCallback;

/** Wires the food tooltip and HUD: the server's food stats, and the tooltip component's client half. */
public final class FoodHudClient {
	private FoodHudClient() {
	}

	public static void initialize() {
		ClientPlayNetworking.registerGlobalReceiver(FoodStatsPayload.TYPE,
				(payload, context) -> FoodHud.accept(context.client(), payload));
		com.yeyito.littlechemistry.client.ClientDisconnect.register((net.minecraft.client.Minecraft client) -> FoodHud.reset());
		ClientTooltipComponentCallback.EVENT.register(component ->
				component instanceof FoodTooltip food ? new ClientFoodTooltip(food) : null);
	}
}
