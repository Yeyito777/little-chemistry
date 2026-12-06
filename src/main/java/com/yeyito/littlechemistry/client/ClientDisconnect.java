package com.yeyito.littlechemistry.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.minecraft.client.Minecraft;

/**
 * Client clean-up on leaving a server, run on the render thread. Fabric fires
 * {@link ClientPlayConnectionEvents#DISCONNECT} from the Netty thread when the connection drops, so clearing
 * render-thread state there races the client tick (a ConcurrentModificationException in the atlas tick) and
 * GPU work fails outright ("RenderSystem called from wrong thread"). Tasks keep their registration order.
 */
public final class ClientDisconnect {
	private ClientDisconnect() {
	}

	public static void register(Runnable action) {
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(action));
	}

	public static void register(java.util.function.Consumer<Minecraft> action) {
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> action.accept(client)));
	}
}
