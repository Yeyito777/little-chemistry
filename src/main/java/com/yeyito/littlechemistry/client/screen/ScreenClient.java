package com.yeyito.littlechemistry.client.screen;

import com.yeyito.littlechemistry.screen.DynamicScreenMenu;
import com.yeyito.littlechemistry.screen.ScreenValuesPayload;
import com.yeyito.littlechemistry.screen.WidgetMenu;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.screens.MenuScreens;

/** Client wiring for generated screens and world displays. */
public final class ScreenClient {
	private ScreenClient() {
	}

	public static void initialize() {
		MenuScreens.register(DynamicScreenMenu.TYPE, DynamicScreenScreen::new);
		ClientPlayNetworking.registerGlobalReceiver(ScreenValuesPayload.TYPE, (payload, context) -> {
			var player = context.player();
			if (player != null && player.containerMenu.containerId == payload.containerId()
					&& player.containerMenu instanceof WidgetMenu menu) {
				menu.widgetSync().accept(payload);
			}
		});
		com.yeyito.littlechemistry.client.ClientDisconnect.register((net.minecraft.client.Minecraft client) -> {
			ScreenTextures.clear(client);
			DisplayRendering.clear();
		});
	}
}
